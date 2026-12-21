using System.IO;
using System.Net.Http;
using System.Text;

namespace IfboardWin.Services;

/// <summary>
/// 同目录安全替换与崩溃恢复工具：
/// · 先在同目录写出全部 .ifbtmp（此阶段不碰原文件，磁盘满时只删 .ifbtmp 即可）；
/// · 再把旧文件改名为同目录 .ifbold，随后把 .ifbtmp 改名为目标文件（全程同目录 rename，不占额外磁盘空间）；
/// · 任意一步失败时，将 .ifbold 改名改回原文件、删除新建文件并清理 .ifbtmp，绝不在此删除未还原的 .ifbold；
/// · 全部步骤成功提交后才删除 .ifbold；
/// · 若程序中途被杀留下 .ifbold / .ifbtmp，下次启动更新前可自动识别并恢复或清理。
/// </summary>
internal static class SafeFileReplacer
{
    public const string TempSuffix = ".ifbtmp";
    public const string OldSuffix = ".ifbold";
    public const int DefaultReadStallTimeoutMs = 30_000;

    /// <summary>
    /// 扫描指定目录中上次中途被杀残留的 .ifbold / .ifbtmp 并自动处理：
    /// · 若存在任何 .ifbtmp，或存在某个 .ifbold 对应的目标文件缺失/为空，判定上次未全部完成 → 将所有 .ifbold 改名还原回原文件，再删除 .ifbtmp；
    /// · 若已无 .ifbtmp 且所有 .ifbold 对应的目标文件均存在且非空，判定上次已全部换完、仅清理阶段中断 → 删掉残余 .ifbold。
    /// </summary>
    public static void RecoverDirectory(string directory, SearchOption searchOption = SearchOption.TopDirectoryOnly)
    {
        if (string.IsNullOrWhiteSpace(directory) || !Directory.Exists(directory))
            return;

        string[] temps;
        string[] olds;
        try
        {
            temps = Directory.GetFiles(directory, "*" + TempSuffix, searchOption);
            olds = Directory.GetFiles(directory, "*" + OldSuffix, searchOption);
        }
        catch
        {
            return;
        }

        if (temps.Length == 0 && olds.Length == 0)
            return;

        var incomplete = temps.Length > 0;
        if (!incomplete)
        {
            foreach (var oldPath in olds)
            {
                var target = oldPath[..^OldSuffix.Length];
                if (!File.Exists(target) || new FileInfo(target).Length == 0)
                {
                    incomplete = true;
                    break;
                }
            }
        }

        if (incomplete)
        {
            foreach (var oldPath in olds)
            {
                var target = oldPath[..^OldSuffix.Length];
                try
                {
                    File.Move(oldPath, target, overwrite: true);
                }
                catch
                {
                    // 若文件被暂时占用，保留 .ifbold 供下次再恢复
                }
            }
        }
        else
        {
            foreach (var oldPath in olds)
            {
                try { File.Delete(oldPath); } catch { }
            }
        }

        foreach (var tmpPath in temps)
        {
            try { File.Delete(tmpPath); } catch { }
        }
    }

    /// <summary>恢复单个目标文件可能残留的 .ifbold / .ifbtmp（用于单一模型文件等场景）</summary>
    public static void RecoverFile(string targetPath)
    {
        var tmpPath = targetPath + TempSuffix;
        var oldPath = targetPath + OldSuffix;

        if (File.Exists(oldPath))
        {
            var needRestore = File.Exists(tmpPath) || !File.Exists(targetPath) || new FileInfo(targetPath).Length == 0;
            if (needRestore)
            {
                try { File.Move(oldPath, targetPath, overwrite: true); } catch { }
            }
            else
            {
                try { File.Delete(oldPath); } catch { }
            }
        }

        if (File.Exists(tmpPath))
        {
            try { File.Delete(tmpPath); } catch { }
        }
    }

    /// <summary>
    /// 恢复目录级原子切换（如万象词库目录）中途被杀留下的 .ifbold / 旧版 .rollback 与 .part：
    /// · 目标目录缺失而备份目录存在 → 改名还原回目标目录；
    /// · 目标目录、备份目录与 .part 同时存在 → 上次未完成，还原备份并删 .part；
    /// · 目标目录与备份目录存在且无 .part → 上次已切完，仅清理备份目录。
    /// </summary>
    public static void RecoverDirectorySwap(string targetDir, string? tempDir = null, string? legacyOldDir = null)
    {
        var candidates = new List<string> { targetDir + OldSuffix };
        if (!string.IsNullOrWhiteSpace(legacyOldDir))
            candidates.Add(legacyOldDir!);

        var hasTemp = !string.IsNullOrWhiteSpace(tempDir) && Directory.Exists(tempDir);
        foreach (var oldDir in candidates)
        {
            if (!Directory.Exists(oldDir)) continue;

            if (!Directory.Exists(targetDir))
            {
                Directory.Move(oldDir, targetDir);
            }
            else if (hasTemp)
            {
                Directory.Delete(targetDir, recursive: true);
                Directory.Move(oldDir, targetDir);
            }
            else
            {
                try { Directory.Delete(oldDir, recursive: true); } catch { }
            }
        }

        if (hasTemp)
        {
            try { Directory.Delete(tempDir!, recursive: true); } catch { }
        }
    }

    /// <summary>单文件原子写入文本，失败时清理 .ifbtmp</summary>
    public static void WriteTextAtomically(string targetPath, string text) =>
        WriteBytesAtomically(targetPath, new UTF8Encoding(false).GetBytes(text));

    /// <summary>单文件原子写入字节，失败时清理 .ifbtmp</summary>
    public static void WriteBytesAtomically(string targetPath, byte[] bytes)
    {
        var dir = Path.GetDirectoryName(targetPath);
        if (!string.IsNullOrEmpty(dir))
            Directory.CreateDirectory(dir);

        var tmp = targetPath + TempSuffix;
        try
        {
            File.WriteAllBytes(tmp, bytes);
            File.Move(tmp, targetPath, overwrite: true);
        }
        catch
        {
            try { if (File.Exists(tmp)) File.Delete(tmp); } catch { }
            throw;
        }
    }

    /// <summary>
    /// 流式下载到目标路径：响应头和每次读取正文均独立计时，连续超过 stallTimeoutMs 没收到新数据即放弃该源；
    /// 用户取消 ct 时立即抛出 OperationCanceledException；失败时清理残缺目标文件。
    /// </summary>
    public static async Task DownloadToFileWithStallTimeoutAsync(
        HttpClient http,
        string url,
        string destPath,
        int stallTimeoutMs = DefaultReadStallTimeoutMs,
        Action<long>? onBytesWritten = null,
        CancellationToken ct = default)
    {
        ct.ThrowIfCancellationRequested();
        var dir = Path.GetDirectoryName(destPath);
        if (!string.IsNullOrEmpty(dir))
            Directory.CreateDirectory(dir);

        using var stall = CancellationTokenSource.CreateLinkedTokenSource(ct);
        stall.CancelAfter(stallTimeoutMs);
        try
        {
            using var resp = await http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead, stall.Token);
            resp.EnsureSuccessStatusCode();
            await using var src = await resp.Content.ReadAsStreamAsync(stall.Token);
            await using var dst = new FileStream(destPath, FileMode.Create, FileAccess.Write, FileShare.None, 128 * 1024, useAsync: true);
            var buf = new byte[128 * 1024];
            long total = 0;
            while (true)
            {
                stall.CancelAfter(stallTimeoutMs);
                var n = await src.ReadAsync(buf.AsMemory(0, buf.Length), stall.Token);
                if (n <= 0) break;
                await dst.WriteAsync(buf.AsMemory(0, n), ct);
                total += n;
                onBytesWritten?.Invoke(total);
            }
            await dst.FlushAsync(ct);
        }
        catch (OperationCanceledException ex) when (!ct.IsCancellationRequested)
        {
            TryDeleteFile(destPath);
            var sec = stallTimeoutMs >= 1000 ? $"{stallTimeoutMs / 1000} 秒" : $"{stallTimeoutMs} 毫秒";
            throw new TimeoutException($"下载超时：连续 {sec} 没有收到新数据。", ex);
        }
        catch
        {
            TryDeleteFile(destPath);
            throw;
        }
    }

    internal static void TryDeleteFile(string path)
    {
        try { if (File.Exists(path)) File.Delete(path); } catch { }
    }

    /// <summary>
    /// 多文件同目录原子替换事务：支持替换文件（从源文件/字节数组/直接移动已有暂存文件）和事务性删除。
    /// 必须显式调用 Commit() 才会清理 .ifbold；未 Commit 时 Dispose() 或 Rollback() 会自动改名退回。
    /// </summary>
    public sealed class FileSwapSession : IDisposable
    {
        private enum EntryKind { CopyFromFile, WriteBytes, MoveExistingFile, DeleteOnly }

        private sealed record PlanEntry(EntryKind Kind, string TargetPath, string? SourcePath, byte[]? Bytes);

        private sealed record SwappedEntry(string TargetPath, string OldPath, bool HadOld, bool MovedFromExternal, string? ExternalSource);

        private readonly List<PlanEntry> _plan = [];
        private readonly List<string> _createdTemps = [];
        private readonly List<SwappedEntry> _swapped = [];
        private bool _committed;
        private bool _rolledBack;

        public void StageCopy(string sourcePath, string targetPath) =>
            _plan.Add(new(EntryKind.CopyFromFile, targetPath, sourcePath, null));

        public void StageBytes(byte[] bytes, string targetPath) =>
            _plan.Add(new(EntryKind.WriteBytes, targetPath, null, bytes));

        /// <summary>适用于源文件和目标文件已在同一目录（如 .gram.part → .gram），零拷贝直接改名</summary>
        public void StageMove(string sameDirSourcePath, string targetPath) =>
            _plan.Add(new(EntryKind.MoveExistingFile, targetPath, sameDirSourcePath, null));

        public void StageDelete(string targetPath) =>
            _plan.Add(new(EntryKind.DeleteOnly, targetPath, null, null));

        /// <summary>执行两阶段切换：先写完所有 .ifbtmp，再全部同目录改名切换。任一步失败立即回滚并重抛。</summary>
        public void Apply(Action<string>? beforeMoveTarget = null)
        {
            // 先对涉及目录做崩溃残留恢复，保证现场干净
            foreach (var dir in _plan.Select(p => Path.GetDirectoryName(p.TargetPath)).Where(d => !string.IsNullOrEmpty(d)).Distinct(StringComparer.OrdinalIgnoreCase))
                RecoverDirectory(dir!);

            // 阶段 1：先把所有需要落盘的新文件写到同目录 .ifbtmp（此时完全不碰原文件）
            var tmpMap = new Dictionary<int, string>();
            try
            {
                for (var i = 0; i < _plan.Count; i++)
                {
                    var p = _plan[i];
                    if (p.Kind is EntryKind.DeleteOnly or EntryKind.MoveExistingFile) continue;

                    var parent = Path.GetDirectoryName(p.TargetPath);
                    if (!string.IsNullOrEmpty(parent))
                        Directory.CreateDirectory(parent);

                    var tmp = p.TargetPath + TempSuffix;
                    _createdTemps.Add(tmp);
                    if (p.Kind == EntryKind.CopyFromFile)
                        File.Copy(p.SourcePath!, tmp, overwrite: true);
                    else if (p.Kind == EntryKind.WriteBytes)
                        File.WriteAllBytes(tmp, p.Bytes!);
                    tmpMap[i] = tmp;
                }
            }
            catch
            {
                CleanupTemps();
                throw;
            }

            // 阶段 2：逐个把旧文件改名成同目录 .ifbold，再把新文件改名成目标文件
            try
            {
                for (var i = 0; i < _plan.Count; i++)
                {
                    var p = _plan[i];
                    var oldPath = p.TargetPath + OldSuffix;
                    var hadOld = false;
                    if (File.Exists(p.TargetPath))
                    {
                        File.Move(p.TargetPath, oldPath, overwrite: true);
                        hadOld = true;
                    }

                    var movedExternal = p.Kind == EntryKind.MoveExistingFile;
                    _swapped.Add(new(p.TargetPath, oldPath, hadOld, movedExternal, movedExternal ? p.SourcePath : null));

                    beforeMoveTarget?.Invoke(p.TargetPath);

                    if (p.Kind == EntryKind.DeleteOnly)
                    {
                        continue;
                    }
                    else if (p.Kind == EntryKind.MoveExistingFile)
                    {
                        var parent = Path.GetDirectoryName(p.TargetPath);
                        if (!string.IsNullOrEmpty(parent))
                            Directory.CreateDirectory(parent);
                        File.Move(p.SourcePath!, p.TargetPath, overwrite: true);
                    }
                    else
                    {
                        File.Move(tmpMap[i], p.TargetPath, overwrite: true);
                    }
                }
            }
            catch
            {
                Rollback();
                throw;
            }
        }

        /// <summary>全部外部步骤（例如写元信息、部署前准备）都成功后调用，删除所有 .ifbold</summary>
        public void Commit()
        {
            if (_committed || _rolledBack) return;
            _committed = true;
            foreach (var s in _swapped)
            {
                if (s.HadOld && File.Exists(s.OldPath))
                    TryDeleteFile(s.OldPath);
            }
            CleanupTemps();
        }

        /// <summary>逆序把所有 .ifbold 改名改回原文件，删除新建文件，清理 .ifbtmp（绝不删未还原的 .ifbold）</summary>
        public void Rollback()
        {
            if (_committed || _rolledBack) return;
            _rolledBack = true;

            for (var i = _swapped.Count - 1; i >= 0; i--)
            {
                var s = _swapped[i];
                try
                {
                    if (s.MovedFromExternal && s.ExternalSource != null && File.Exists(s.TargetPath) && !File.Exists(s.ExternalSource))
                    {
                        // 把原同目录暂存文件（如 .gram.part）移回原位，保留断点缓存
                        File.Move(s.TargetPath, s.ExternalSource, overwrite: true);
                    }

                    if (s.HadOld)
                    {
                        if (File.Exists(s.OldPath))
                            File.Move(s.OldPath, s.TargetPath, overwrite: true);
                    }
                    else
                    {
                        if (File.Exists(s.TargetPath))
                            File.Delete(s.TargetPath);
                    }
                }
                catch
                {
                    // 回滚单个文件失败时绝不删除 .ifbold，留待下次启动 RecoverDirectory 自动还原
                }
            }

            CleanupTemps();
        }

        private void CleanupTemps()
        {
            foreach (var tmp in _createdTemps)
                TryDeleteFile(tmp);
            _createdTemps.Clear();
        }

        public void Dispose()
        {
            if (!_committed && !_rolledBack && (_swapped.Count > 0 || _createdTemps.Count > 0))
                Rollback();
        }
    }
}
