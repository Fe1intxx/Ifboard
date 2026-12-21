using System.IO;
using System.Text;
using IfboardWin.Models;
using IfboardWin.Services;
using Xunit;

namespace IfboardWin.Tests;

public class CompletionsAndFuzzyTests
{
    [Fact]
    public void CompletionsParseSerializeAndImportPreserveFormat()
    {
        const string sample = """
        # comment line
        alice@example.com
        gm = alice.work@gmail.com
        addr	北京市朝阳区测试路 1 号
        """;

        var list = CompletionsService.Parse(sample);
        Assert.Equal(3, list.Count);
        Assert.Null(list[0].Trigger);
        Assert.Equal("alice@example.com", list[0].Value);
        Assert.Equal("gm", list[1].Trigger);
        Assert.Equal("alice.work@gmail.com", list[1].Value);
        Assert.Equal("addr", list[2].Trigger);
        Assert.Equal("北京市朝阳区测试路 1 号", list[2].Value);

        var serialized = CompletionsService.Serialize(list);
        Assert.Contains("alice@example.com\n", serialized);
        Assert.Contains("gm = alice.work@gmail.com\n", serialized);
        Assert.Contains("addr = 北京市朝阳区测试路 1 号\n", serialized);

        // 批量导入去重与跳过无效行
        var (merged, stats) = CompletionsService.MergeImport(list, "gm = alice.work@gmail.com\nwx = my_wechat_id\n中文无触发\n");
        Assert.Equal(1, stats.Added);
        Assert.Equal(1, stats.SkippedDuplicates);
        Assert.Equal(1, stats.SkippedInvalid);
        Assert.Equal(4, merged.Count);
    }

    [Fact]
    public void CompletionsValidationCatchesBadInputsAndWarnsOnSharedTrigger()
    {
        var existing = new List<CompletionsService.Entry>
        {
            new("a@example.com", "gm")
        };

        Assert.False(CompletionsService.Validate("", null).IsValid);
        Assert.False(CompletionsService.Validate("测试中文", null).IsValid); // 中文必须有触发字母
        Assert.False(CompletionsService.Validate("abc", null).IsValid);       // 长度 ≤ 4 无触发字母无效
        Assert.False(CompletionsService.Validate("测试中文", "a").IsValid);    // 触发字母 < 2 位
        Assert.False(CompletionsService.Validate("测试中文", "1abc").IsValid); // 非字母开头
        Assert.False(CompletionsService.Validate("a@example.com", "gm", existing).IsValid); // 完全重复

        var shared = CompletionsService.Validate("b@example.com", "gm", existing);
        Assert.True(shared.IsValid);
        Assert.NotNull(shared.Warning);

        var direct = CompletionsService.Validate("someone@example.com", "", existing);
        Assert.True(direct.IsValid);
        Assert.Contains("some", direct.PreviewText);
    }

    [Fact]
    public void AllElevenFuzzyPinyinGroupsRoundTripInRimeIceAndDoublePinyin()
    {
        var prefs = new RimePreferences
        {
            FuzzyZZh = true,
            FuzzyCCh = false,
            FuzzySSh = true,
            FuzzyNL = true,
            FuzzyFH = true,
            FuzzyRL = true,
            FuzzyAnAng = true,
            FuzzyEnEng = true,
            FuzzyInIng = true,
            FuzzyIanIang = true,
            FuzzyUanUang = true
        };

        var iceYaml = RimeConfigService.BuildRimeIceCustomYaml(prefs);
        Assert.Contains("derive/^zh/z/", iceYaml);
        Assert.DoesNotContain("derive/^ch/c/", iceYaml);
        Assert.Contains("derive/^sh/s/", iceYaml);
        Assert.Contains("derive/^l/n/", iceYaml);
        Assert.Contains("derive/^f/h/", iceYaml);
        Assert.Contains("derive/^l/r/", iceYaml);
        Assert.Contains("derive/(^|[^iu])ang$/$1an/", iceYaml);
        Assert.Contains("derive/eng$/en/", iceYaml);
        Assert.Contains("derive/ing$/in/", iceYaml);
        Assert.Contains("derive/iang$/ian/", iceYaml);
        Assert.Contains("derive/^([gkhzcs]h?)uang$/$1uan/", iceYaml);

        var parsedIce = new RimePreferences();
        RimeConfigService.ParseFuzzyPinyinIntoPrefs(iceYaml, parsedIce);
        Assert.True(parsedIce.FuzzyZZh);
        Assert.False(parsedIce.FuzzyCCh);
        Assert.True(parsedIce.FuzzySSh);
        Assert.True(parsedIce.FuzzyNL);
        Assert.True(parsedIce.FuzzyFH);
        Assert.True(parsedIce.FuzzyRL);
        Assert.True(parsedIce.FuzzyAnAng);
        Assert.True(parsedIce.FuzzyEnEng);
        Assert.True(parsedIce.FuzzyInIng);
        Assert.True(parsedIce.FuzzyIanIang);
        Assert.True(parsedIce.FuzzyUanUang);

        // 双拼 @before 写法同样往返一致
        var dpYaml = RimeConfigService.BuildDoublePinyinCustomYaml(prefs);
        var parsedDp = new RimePreferences();
        RimeConfigService.ParseFuzzyPinyinIntoPrefs(dpYaml, parsedDp);
        Assert.True(parsedDp.FuzzyZZh);
        Assert.False(parsedDp.FuzzyCCh);
        Assert.True(parsedDp.FuzzyUanUang);
    }

    [Fact]
    public void LegacyThreeSwitchFuzzyFormatAndLegacyAnAngAreRecognizedAndCommentsIgnored()
    {
        const string legacyYaml = """
        patch:
          speller/algebra/+:
            # - derive/^f/h/
            - derive/^([zcs])h/$1/
            - derive/^([zcs])([^h])/$1h$2/
            - derive/ang$/an/
            - derive/eng$/en/
        """;

        var prefs = new RimePreferences();
        RimeConfigService.ParseFuzzyPinyinIntoPrefs(legacyYaml, prefs);

        Assert.True(prefs.FuzzyZZh);
        Assert.True(prefs.FuzzyCCh);
        Assert.True(prefs.FuzzySSh);
        Assert.True(prefs.FuzzyZhChSh);
        Assert.True(prefs.FuzzyAnAng);
        Assert.True(prefs.FuzzyEnEng);
        Assert.False(prefs.FuzzyFH);       // 注释行不能误认
        Assert.False(prefs.FuzzyInIng);
        Assert.False(prefs.FuzzyIanIang);  // legacy ang$/an 不能串扰 ian/iang
        Assert.False(prefs.FuzzyUanUang);  // legacy ang$/an 不能串扰 uan/uang
    }

    [Fact]
    public void WindowsUiContainsNoTouchOnlyFeaturesOrNetdiskLabel()
    {
        // 从测试 bin 目录向上定位 MainWindow.xaml 做静态防回归检查
        var dir = new DirectoryInfo(AppContext.BaseDirectory);
        string? mainXamlPath = null;
        while (dir != null)
        {
            var candidate = Path.Combine(dir.FullName, "IfboardWin", "MainWindow.xaml");
            if (File.Exists(candidate)) { mainXamlPath = candidate; break; }
            dir = dir.Parent;
        }
        if (mainXamlPath == null) return;

        var xaml = File.ReadAllText(mainXamlPath, Encoding.UTF8);
        string[] forbidden = ["滑行输入", "按键下滑", "误触纠正", "长按空格", "分体键盘", "键盘高度", "九键", "14 键", "14键", "磁贴", "网盘"];
        foreach (var word in forbidden)
            Assert.DoesNotContain(word, xaml);
    }

    [Fact]
    public void MergeKeepsBothSidesEdits()
    {
        var merged = CompletionsService.Merge(
            "# 说明\nmail = a@x.com\nhello world one\nold = gone\n",
            "# 说明\nmail = b@x.com\nhello world one\nold = gone\nnew1 = mine\n",
            "# 说明\nmail = a@x.com\nold = gone\nnew2 = cloud\n");
        Assert.Equal("# 说明\nmail = b@x.com\nold = gone\nnew1 = mine\nnew2 = cloud\n", merged);
        Assert.Equal("a = 1\nb = 2\n", CompletionsService.Merge(null, "a = 1\n", "b = 2\n"));
    }

    [Fact]
    public void EditingWhileCloudAddsAWordKeepsBothAndTheComments()
    {
        var dir = Directory.CreateTempSubdirectory("ifb-comp").FullName;
        try
        {
            var path = CompletionsService.FilePath(dir);
            File.WriteAllText(path, "# 我的备注\nmail = a@x.com\n");
            var text = CompletionsService.ReadText(dir);
            var list = CompletionsService.Parse(text);
            File.AppendAllText(path, "cloud = 云端加的\n");
            list.Add(new CompletionsService.Entry("本机加的", "local"));
            var merged = CompletionsService.ApplyEdit(text, list, dir);
            Assert.Equal("# 我的备注\nmail = a@x.com\nlocal = 本机加的\ncloud = 云端加的\n", merged);
            Assert.Equal(merged, File.ReadAllText(path));
        }
        finally { Directory.Delete(dir, true); }
    }
}
