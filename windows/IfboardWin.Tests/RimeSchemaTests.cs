using IfboardWin.Models;
using IfboardWin.Services;
using Xunit;

namespace IfboardWin.Tests;

public class RimeSchemaTests
{
    [Fact]
    public void SchemaListKeepsPrimaryFirstAndUserSchemas()
    {
        var prefs = new RimePreferences { PrimarySchema = "double_pinyin_sogou", KeepBothSchemas = true, ExtraSchemas = ["my_schema"] };
        Assert.Equal(["double_pinyin_sogou", "rime_ice", "my_schema"], RimeConfigService.SchemaList(prefs));

        prefs.PrimarySchema = "rime_ice";
        Assert.Equal(["rime_ice", "double_pinyin_flypy", "my_schema"], RimeConfigService.SchemaList(prefs));

        // 自己的方案当默认时不能重复出现
        prefs.PrimarySchema = "my_schema";
        prefs.KeepBothSchemas = false;
        Assert.Equal(["my_schema"], RimeConfigService.SchemaList(prefs));
    }

    [Fact]
    public void FuzzyRulesGoBeforeTheKeyMapping()
    {
        var yaml = RimeConfigService.BuildDoublePinyinCustomYaml(new RimePreferences
        {
            FuzzyZhChSh = true, FuzzyInIng = true, KeepRawFlypyPreedit = true, EnableCorrection = false
        });
        Assert.Contains("  speller/algebra/@before 0: derive/^([zcs])h/$1/", yaml);
        Assert.Contains("  speller/algebra/@before 3: derive/in$/ing/", yaml);
        Assert.DoesNotContain("derive/eng$/en/", yaml);
        Assert.Contains(@"    - xform/(?<=[A-Z])\s(?=[A-Z])//", yaml);
        Assert.Contains("translator/enable_correction: false", yaml);
        Assert.Contains(LearnLua.ProcessorPatchLine, yaml);
        Assert.Contains(LearnLua.SegmentorPatchLine, yaml);
    }

    [Fact]
    public void OtherDoublePinyinPatchesAreSynced()
    {
        var files = SettingsSyncEngine.Scopes.Single(s => s.Subdir == "windows").Files;
        Assert.Contains("double_pinyin_mspy.custom.yaml", files);
        Assert.Equal(files.Length, files.Distinct().Count());
        Assert.DoesNotContain("double_pinyin_flypy", RimeSchemaCatalog.OtherDoublePinyin);
    }
}
