/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * Ifboard: 让「拼音词库」里导入的词在雾凇、九键和各种双拼里都打得出来。
 *
 * 那一页的词库原本只给 Fcitx 自带的拼音用，Rime 不读。这里把启用的词库合成一份 Rime 附加词库包
 * （ifb_user.dict.yaml，方案里写着 packs: [ifb_user]），主词库不用重编，几秒就好；没有词库时删掉这份文件。
 */
package org.fcitx.fcitx5.android.ifboard

import android.content.Context
import android.widget.Toast
import androidx.core.content.edit
import androidx.preference.PreferenceManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.fcitx.fcitx5.android.FcitxApplication
import org.fcitx.fcitx5.android.core.data.DataManager
import org.fcitx.fcitx5.android.data.pinyin.PinyinDictManager
import org.fcitx.fcitx5.android.data.pinyin.dict.LibIMEDictionary
import timber.log.Timber
import java.io.File

object UserDicts {
    private const val PACK = "ifb_user"
    private const val PREF_SIGNATURE = "ifb_user_dicts_signature"
    /** 转换规则变了就加一，让旧结果重做 */
    private const val FORMAT = 1
    /** 比一般生词靠前、比常用词靠后 */
    private const val WEIGHT = 1000

    private val lock = Mutex()

    @Volatile
    private var parserCache: UserDictText? = null

    private fun pack(ctx: Context) = File(RimeSchemas.userDir(ctx), "$PACK.dict.yaml")
    private fun table(ctx: Context) = File(RimeSchemas.userDir(ctx), "build/$PACK.table.bin")

    fun parser(): UserDictText = parserCache ?: File(
        DataManager.dataDir, "usr/share/rime-data/cn_dicts/8105.dict.yaml"
    ).useLines { UserDictText.from(it) }.also { parserCache = it }

    private fun enabled() = PinyinDictManager.listDictionaries().filterIsInstance<LibIMEDictionary>()
        .filter { it.isEnabled }

    private fun signature(dicts: List<LibIMEDictionary>): String =
        if (dicts.isEmpty()) "" else dicts.joinToString("|", prefix = "$FORMAT|") {
            "${it.name}:${it.file.length()}:${it.file.lastModified()}"
        }

    /** 词库增删、开关之后调用；没有变化时什么也不做 */
    fun sync(ctx: Context, quiet: Boolean = false) {
        val app = ctx.applicationContext
        FcitxApplication.getInstance().coroutineScope.launch {
            try {
                val message = withContext(Dispatchers.IO) { lock.withLock { rebuild(app) } } ?: return@launch
                if (!quiet) toast(app, message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Timber.w(e, "user dictionaries not applied")
                toast(app, "词库没有加进去：${e.message}")
            }
        }
    }

    private suspend fun toast(ctx: Context, text: String) = withContext(Dispatchers.Main) {
        Toast.makeText(ctx, text, Toast.LENGTH_LONG).show()
    }

    private suspend fun rebuild(ctx: Context): String? {
        val sp = PreferenceManager.getDefaultSharedPreferences(ctx)
        val dicts = enabled()
        val signature = signature(dicts)
        val target = pack(ctx)
        if (signature == sp.getString(PREF_SIGNATURE, "") && target.isFile == dicts.isNotEmpty()) return null
        var words = 0
        if (dicts.isEmpty()) {
            target.delete()
            table(ctx).delete()
        } else {
            val tmp = File(target.parentFile, "$PACK.ifbtmp")
            try {
                words = write(ctx, dicts, tmp)
                if (!tmp.renameTo(target)) error("无法写入词库文件")
            } finally {
                tmp.delete()
            }
        }
        val ok = IfboardSync.rimeDeploy()
        if (!ok) error("词库编译没有成功")
        sp.edit { putString(PREF_SIGNATURE, signature) }
        return when {
            dicts.isEmpty() -> "已停用导入的词库"
            words == 0 -> "导入的词库里没有能用的拼音词"
            else -> "导入的 $words 个词已经可以打出来了"
        }
    }

    private fun write(ctx: Context, dicts: List<LibIMEDictionary>, out: File): Int {
        val parser = parser()
        var words = 0
        out.bufferedWriter().use { w ->
            w.write("# Ifboard 自动生成：「拼音词库」里导入的词。改这个文件没有用，会被覆盖\n---\nname: $PACK\n")
            // 引擎靠内容判断要不要重编，版本号跟着词库变就行
            w.write("version: \"${signature(dicts).hashCode().toUInt()}\"\nsort: by_weight\n...\n")
            for (dict in dicts) {
                val text = File(ctx.cacheDir, "ifb_user_dict.txt")
                try {
                    dict.toTextDictionary(text)
                    text.useLines { lines ->
                        words += parser.convert(lines) {
                            w.write("${it.word}\t${it.syllables.joinToString(" ")}\t$WEIGHT\n")
                        }.words
                    }
                } finally {
                    text.delete()
                }
            }
        }
        return words
    }

    /**
     * 把下载来的文本词库（.txt、Rime 的 .yaml）整理成引擎认的格式。
     * 编码不是拼音时抛出说明：以前会悄悄导入一个空词库
     */
    fun normalize(source: File, dest: File): UserDictText.Report {
        val parser = parser()
        val report = dest.bufferedWriter().use { w ->
            parser.convert(UserDictText.decode(source.readBytes()).lineSequence()) {
                w.write("${it.word} ${it.syllables.joinToString("'")} 0\n")
            }
        }
        if (report.words == 0 || report.notPinyin) {
            error(
                if (report.bad > 0) "这份词库的编码不是拼音（多半是音形或五笔码表），拼音和双拼都用不上。码表要做成输入方案，再到「输入方案」里导入"
                else "文件里没有找到词"
            )
        }
        return report
    }
}
