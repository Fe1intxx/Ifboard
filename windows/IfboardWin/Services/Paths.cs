using System.IO;
using Microsoft.Win32;

namespace IfboardWin.Services;

public static class Paths
{
    // 取自 IfboardWin.csproj 的 <Version>，发版只需改 csproj 和 IfboardSetup.iss
    public static readonly string AppVersion =
        (typeof(Paths).Assembly.GetName().Version ?? new Version(0, 0, 0)).ToString(3);
    public static string UserAgent => $"Ifboard-Windows/{AppVersion}";

    public static string RimeUserDir =>
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "Rime");

    public static string IfboardDataDir =>
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Ifboard");

    public static string SettingsFile => Path.Combine(IfboardDataDir, "settings.json");
    public static string WebDavFile => Path.Combine(IfboardDataDir, "webdav.dat");
    public static string GrammarMetaFile => Path.Combine(IfboardDataDir, "grammar_meta.json");
    public static string SettingsSyncStateFile => Path.Combine(IfboardDataDir, "settings_sync_state.json");

    public static string GrammarFile => Path.Combine(RimeUserDir, "wanxiang-lts-zh-hans.gram");
    public static string GrammarPartFile => Path.Combine(RimeUserDir, "wanxiang-lts-zh-hans.gram.part");
    public static string InstallationYaml => Path.Combine(RimeUserDir, "installation.yaml");
    public static string DefaultCustomYaml => Path.Combine(RimeUserDir, "default.custom.yaml");
    public static string DefaultYaml => Path.Combine(RimeUserDir, "default.yaml");
    public static string FlypyCustomYaml => Path.Combine(RimeUserDir, "double_pinyin_flypy.custom.yaml");
    public static string RimeIceCustomYaml => Path.Combine(RimeUserDir, "rime_ice.custom.yaml");
    public static string WeaselCustomYaml => Path.Combine(RimeUserDir, "weasel.custom.yaml");

    public static string? FindWeaselDir()
    {
        var candidates = new List<string>();

        foreach (var root in new[]
        {
            Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles),
            Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86)
        })
        {
            if (string.IsNullOrEmpty(root)) continue;
            var rime = Path.Combine(root, "Rime");
            if (!Directory.Exists(rime)) continue;
            candidates.AddRange(
                Directory.GetDirectories(rime, "weasel-*")
                    .OrderByDescending(d => d, StringComparer.OrdinalIgnoreCase)
            );
        }

        foreach (var view in new[] { RegistryView.Registry64, RegistryView.Registry32 })
        {
            try
            {
                using var baseKey = RegistryKey.OpenBaseKey(RegistryHive.LocalMachine, view);
                using var key = baseKey.OpenSubKey(@"SOFTWARE\Rime\Weasel");
                var root = key?.GetValue("WeaselRoot") as string;
                if (!string.IsNullOrWhiteSpace(root))
                    candidates.Insert(0, root);
            }
            catch
            {
                // 忽略无权限或键不存在
            }
        }

        return candidates.FirstOrDefault(d => File.Exists(Path.Combine(d, "WeaselDeployer.exe")));
    }

    public static string? FindWeaselDeployer()
    {
        var dir = FindWeaselDir();
        return dir == null ? null : Path.Combine(dir, "WeaselDeployer.exe");
    }

    public static string? FindWeaselServer()
    {
        var dir = FindWeaselDir();
        return dir == null ? null : Path.Combine(dir, "WeaselServer.exe");
    }

    /// <summary>尝试定位历史上小狼毫同步目录中的旧版 webdav_config.json，方便一键导入迁移</summary>
    public static string? FindLegacyWebDavJson()
    {
        var candidates = new List<string>();
        var inst = ReadInstallationSyncDir();
        if (!string.IsNullOrWhiteSpace(inst))
            candidates.Add(Path.Combine(inst, "webdav_config.json"));

        var docs = Environment.GetFolderPath(Environment.SpecialFolder.MyDocuments);
        candidates.Add(Path.Combine(docs, "RimeSync", "webdav_config.json"));

        var userProfile = Environment.GetFolderPath(Environment.SpecialFolder.UserProfile);
        candidates.Add(Path.Combine(userProfile, "OneDrive", "文档", "RimeSync", "webdav_config.json"));
        candidates.Add(Path.Combine(userProfile, "OneDrive", "Documents", "RimeSync", "webdav_config.json"));

        return candidates.FirstOrDefault(File.Exists);
    }

    /// <summary>同步目录；写成相对路径时和小狼毫一样从用户文件夹算起</summary>
    public static string? ReadInstallationSyncDir() => ResolveSyncDir(ReadInstallationValue("sync_dir"), RimeUserDir);

    internal static string? ResolveSyncDir(string? dir, string rimeUserDir)
    {
        if (string.IsNullOrWhiteSpace(dir)) return null;
        try { return Path.IsPathFullyQualified(dir) ? dir : Path.GetFullPath(Path.Combine(rimeUserDir, dir)); }
        catch (Exception ex) when (ex is ArgumentException or NotSupportedException or PathTooLongException) { return null; }
    }

    public static string? ReadInstallationId() => ReadInstallationValue("installation_id");

    private static string? ReadInstallationValue(string key)
    {
        if (!File.Exists(InstallationYaml)) return null;
        var prefix = key + ":";
        foreach (var line in File.ReadLines(InstallationYaml))
        {
            var trimmed = line.Trim();
            if (!trimmed.StartsWith(prefix, StringComparison.OrdinalIgnoreCase))
                continue;

            return UnquoteYaml(trimmed[prefix.Length..].Trim());
        }
        return null;
    }

    /// <summary>取出一个 YAML 单行值：去引号、去行尾注释；双引号里的 \\ 是一个反斜杠，单引号里的 '' 是一个单引号</summary>
    internal static string? UnquoteYaml(string raw)
    {
        if (raw.Length == 0) return null;
        var quote = raw[0];
        if (quote is '"' or '\'')
        {
            var sb = new System.Text.StringBuilder();
            for (var i = 1; i < raw.Length; i++)
            {
                var c = raw[i];
                var next = i + 1 < raw.Length ? raw[i + 1] : '\0';
                if (quote == '"' && c == '\\' && next is ('\\' or '"' or '/')) { sb.Append(next); i++; }
                else if (c != quote) sb.Append(c);
                else if (quote == '\'' && next == '\'') { sb.Append(c); i++; }
                else return sb.ToString().Trim();
            }
        }
        // 前面有空格的 # 才是注释，路径里可以有 #
        var comment = raw.IndexOf(" #", StringComparison.Ordinal);
        if (comment >= 0) raw = raw[..comment];
        return raw.Trim().Trim('\'', '"');
    }
}
