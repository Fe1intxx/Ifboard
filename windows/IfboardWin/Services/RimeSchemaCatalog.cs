using System.IO;

namespace IfboardWin.Services;

public enum SchemaCategory
{
    FullPinyin,
    DoublePinyin,
    ShapeCode,
    BopomofoDialect,
    CustomImported
}

/// <summary>控制中心认识的输入方案。与安卓端 ifboard/RimeSchemas.kt 及 schemas.json 清单保持一致。</summary>
public static class RimeSchemaCatalog
{
    public const string RimeIce = "rime_ice";
    public const string Flypy = "double_pinyin_flypy";
    public const string Moqi = "ifb_moqi_xh";

    public sealed record Option(
        string Id,
        string Name,
        string Note,
        bool IsDoublePinyin,
        SchemaCategory Category = SchemaCategory.DoublePinyin);

    public static readonly Option[] All =
    [
        new(RimeIce, "雾凇全拼", "全拼，推荐大多数人使用", false, SchemaCategory.FullPinyin),
        new("luna_pinyin", "朙月拼音", "全拼（繁体词库）", false, SchemaCategory.FullPinyin),
        new(Flypy, "小鹤双拼", "双拼，常用布局", true, SchemaCategory.DoublePinyin),
        new("double_pinyin", "自然码双拼", "双拼", true, SchemaCategory.DoublePinyin),
        new("double_pinyin_mspy", "微软双拼", "双拼", true, SchemaCategory.DoublePinyin),
        new("double_pinyin_sogou", "搜狗双拼", "双拼", true, SchemaCategory.DoublePinyin),
        new("double_pinyin_abc", "智能 ABC 双拼", "双拼", true, SchemaCategory.DoublePinyin),
        new("double_pinyin_ziguang", "紫光双拼", "双拼", true, SchemaCategory.DoublePinyin),
        new("double_pinyin_jiajia", "拼音加加双拼", "双拼", true, SchemaCategory.DoublePinyin),
        new(Moqi, "墨奇音形", "小鹤双拼加开源的墨奇形码，打满四码自动上屏（形码与小鹤音形不同）", false, SchemaCategory.ShapeCode),
        new("stroke", "五笔画", "用 h s p n z 打横竖撇捺折", false, SchemaCategory.ShapeCode)
    ];

    /// <summary>只给别的方案当依赖、单独启用无意义的方案</summary>
    public static readonly HashSet<string> HelperOnly = new(StringComparer.OrdinalIgnoreCase)
    {
        "melt_eng", "radical_pinyin", "luna_pinyin_fluency", "luna_pinyin_simp", "luna_pinyin_tw", "luna_quanpin"
    };

    /// <summary>小鹤之外的双拼：共用同一份补丁写法</summary>
    public static readonly string[] OtherDoublePinyin =
        All.Where(o => o.IsDoublePinyin && o.Id != Flypy).Select(o => o.Id).ToArray();

    public static Option? Find(string id) => All.FirstOrDefault(o => o.Id == id);

    public static string CategoryTitle(SchemaCategory cat) => cat switch
    {
        SchemaCategory.FullPinyin => "全拼",
        SchemaCategory.DoublePinyin => "双拼（含小鹤）",
        SchemaCategory.ShapeCode => "形码",
        SchemaCategory.BopomofoDialect => "注音与方言",
        SchemaCategory.CustomImported => "自己导入的",
        _ => "自己导入的"
    };

    public static string SchemaFile(string id) => SchemaFile(id, null);
    public static string SchemaFile(string id, string? rimeDir) =>
        Path.Combine(rimeDir ?? Paths.RimeUserDir, id + ".schema.yaml");

    public static string CustomFile(string id) => CustomFile(id, null);
    public static string CustomFile(string id, string? rimeDir) =>
        Path.Combine(rimeDir ?? Paths.RimeUserDir, id + ".custom.yaml");

    public static bool Installed(string id) => Installed(id, null);
    public static bool Installed(string id, string? rimeDir) =>
        id is RimeIce or Flypy || File.Exists(SchemaFile(id, rimeDir));
}
