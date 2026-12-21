using System.IO;
using System.Text;
using IfboardWin.Services;
using Xunit;

namespace IfboardWin.Tests;

public class LearnedWordsTests : IDisposable
{
    private readonly string _tempDir;

    public LearnedWordsTests()
    {
        _tempDir = Path.Combine(Path.GetTempPath(), "ifb-learned-test-" + Guid.NewGuid().ToString("N"));
        Directory.CreateDirectory(_tempDir);
    }

    public void Dispose()
    {
        try { Directory.Delete(_tempDir, recursive: true); } catch { }
    }

    [Fact]
    public void BlockFileIsRegisteredInSharedSyncAndTreatsHeaderOnlyAsEmpty()
    {
        var shared = SettingsSyncEngine.Scopes.Single(s => s.Subdir == "shared");
        Assert.Contains("ifb_learn_block.txt", shared.Files);

        var headerOnly = Encoding.UTF8.GetBytes("# comment\n\n# another\n");
        var withWord = Encoding.UTF8.GetBytes("# comment\nifboard\n");
        Assert.True(SettingsSyncEngine.IsEffectivelyEmpty("ifb_learn_block.txt", headerOnly));
        Assert.False(SettingsSyncEngine.IsEffectivelyEmpty("ifb_learn_block.txt", withWord));
    }

    [Fact]
    public void PreferredFormFavorsDeliberateCapitalsWithWeight4()
    {
        Assert.Equal("Ifboard", LearnedWordsService.PreferredForm(new Dictionary<string, int>
        {
            ["Ifboard"] = 2,
            ["ifboard"] = 7
        }));
        // 边界：2 * 4 == 8 >= 8 → 大写
        Assert.Equal("Ifboard", LearnedWordsService.PreferredForm(new Dictionary<string, int>
        {
            ["Ifboard"] = 2,
            ["ifboard"] = 8
        }));
        // 2 * 4 == 8 < 9 → 小写
        Assert.Equal("ifboard", LearnedWordsService.PreferredForm(new Dictionary<string, int>
        {
            ["Ifboard"] = 2,
            ["ifboard"] = 9
        }));
        Assert.Equal("AirPods", LearnedWordsService.PreferredForm(new Dictionary<string, int>
        {
            ["AirPods"] = 6,
            ["airpods"] = 1
        }));
        Assert.Equal("hello", LearnedWordsService.PreferredForm(new Dictionary<string, int>
        {
            ["hello"] = 30,
            ["Hello"] = 2
        }));
        // 多种大写写法取次数最多的那一种
        Assert.Equal("Ifboard", LearnedWordsService.PreferredForm(new Dictionary<string, int>
        {
            ["Ifboard"] = 3,
            ["IFBOARD"] = 1,
            ["ifboard"] = 10
        }));
    }

    [Fact]
    public void ListBlockAndClearLearnedWordsAcrossSyncSnapshots()
    {
        var dev1 = Path.Combine(_tempDir, "sync", "PC-1");
        var dev2 = Path.Combine(_tempDir, "sync", "Android-1");
        Directory.CreateDirectory(dev1);
        Directory.CreateDirectory(dev2);

        File.WriteAllText(
            Path.Combine(dev1, "ifb_learn.userdb.txt"),
            "# Rime user dictionary\n" +
            "ifboard \tIfboard\tc=2 d=1 t=1\n" +
            "weasel \tWeasel\tc=2 d=1 t=1\n" +
            "deleted \tDeleted\tc=-1 d=1 t=1\n",
            new UTF8Encoding(false));

        File.WriteAllText(
            Path.Combine(dev2, "ifb_learn.userdb.txt"),
            "# Rime user dictionary\n" +
            "ifboard \tifboard\tc=7 d=1 t=1\n" +
            "kotlin \tKotlin\tc=4 d=1 t=1\n",
            new UTF8Encoding(false));

        var list = LearnedWordsService.ListLearned(_tempDir);
        Assert.Equal(3, list.Count);
        // Ifboard 2 次 + ifboard 7 次 → 2*4 >= 7 显示 Ifboard，总次数 9
        Assert.Equal("Ifboard", list[0].Word);
        Assert.Equal(9, list[0].Count);
        Assert.Equal("Kotlin", list[1].Word);
        Assert.Equal(4, list[1].Count);
        Assert.Equal("Weasel", list[2].Word);
        Assert.Equal(2, list[2].Count);

        // 单个删除（大小写不敏感）
        var added = LearnedWordsService.BlockWords(_tempDir, ["IFBOARD"]);
        Assert.Equal(1, added);
        Assert.Contains("ifboard", LearnedWordsService.ReadBlocked(_tempDir));

        var afterSingle = LearnedWordsService.ListLearned(_tempDir);
        Assert.Equal(["Kotlin", "Weasel"], afterSingle.Select(x => x.Word).ToArray());

        // 全部清除
        var cleared = LearnedWordsService.ClearAllLearned(_tempDir);
        Assert.Equal(2, cleared);
        Assert.Empty(LearnedWordsService.ListLearned(_tempDir));
        var blocked = LearnedWordsService.ReadBlocked(_tempDir);
        Assert.Contains("ifboard", blocked);
        Assert.Contains("kotlin", blocked);
        Assert.Contains("weasel", blocked);
    }

    [Fact]
    public async Task ChineseWordsListedAndDeletedByNegativeCountTombstone()
    {
        var syncRoot = Path.Combine(_tempDir, "sync");
        var own = Path.Combine(syncRoot, "PC-Test");
        Directory.CreateDirectory(own);

        var rimeIcePath = Path.Combine(own, "rime_ice.userdb.txt");
        File.WriteAllText(
            rimeIcePath,
            "# Rime user dictionary\n" +
            "#@/db_name\trime_ice\n" +
            "#@/db_type\tuserdb\n" +
            "#@/tick\t99\n" +
            "ni hao \t你好\tc=8 d=1 t=99\n" +
            "a \t啊\tc=39 d=1 t=99\n" +
            "w \tWANG\tc=3 d=1 t=1\n" +
            "jiu de \t旧的\tc=-4 d=0 t=1\n" +
            "li lei \t李雷\tc=12 d=1 t=99\n",
            new UTF8Encoding(false));

        // ifb_learn.userdb.txt 应被忽略，不混进中文词
        File.WriteAllText(
            Path.Combine(own, "ifb_learn.userdb.txt"),
            "# Rime user dictionary\n" +
            "ceshi \t测试词\tc=50 d=1 t=1\n",
            new UTF8Encoding(false));

        var listed = ChineseUserDictService.List(own);
        Assert.Equal(["李雷", "你好"], listed.Select(w => w.Text).ToArray());
        Assert.Equal([12, 8], listed.Select(w => w.Count).ToArray());

        // 直接检查负次数快照内容
        var tombstoneDir = Path.Combine(_tempDir, "tomb");
        var hits = ChineseUserDictService.WriteTombstones(own, tombstoneDir, "你好");
        Assert.Equal(1, hits);
        var tombText = File.ReadAllText(Path.Combine(tombstoneDir, "rime_ice.userdb.txt"), Encoding.UTF8);
        Assert.Contains("#@/db_name\trime_ice", tombText);
        Assert.Contains("ni hao \t你好\tc=-9 d=0 t=99", tombText);
        Assert.DoesNotContain("李雷", tombText);

        // 验证 DeleteAsync 写临时目录 → 调 rimeSync 合并 → 自动删临时目录
        var tempDirPath = Path.Combine(syncRoot, ChineseUserDictService.DeleteDirName);
        var sawTombstoneDuringSync = false;
        var deleted = await ChineseUserDictService.DeleteAsync(syncRoot, "PC-Test", "你好", () =>
        {
            sawTombstoneDuringSync = File.Exists(Path.Combine(tempDirPath, "rime_ice.userdb.txt"));
            // 模拟 Rime /sync 合并后重新导出的快照（你好变成负数）
            File.WriteAllText(
                rimeIcePath,
                "# Rime user dictionary\n#@/tick\t100\nni hao \t你好\tc=-9 d=0 t=100\nli lei \t李雷\tc=12 d=1 t=100\n",
                new UTF8Encoding(false));
            return Task.FromResult(0);
        });

        Assert.True(sawTombstoneDuringSync);
        Assert.True(deleted);
        Assert.False(Directory.Exists(tempDirPath));
        Assert.Equal(["李雷"], ChineseUserDictService.List(own).Select(w => w.Text).ToArray());
    }
}
