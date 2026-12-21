using System.IO;
using System.Text;
using System.Text.Json;
using IfboardWin.Models;
using Microsoft.Win32;

namespace IfboardWin.Services;

public static class AppSettingsService
{
    private const string RunKeyPath = @"Software\Microsoft\Windows\CurrentVersion\Run";
    private const string RunValueName = "IfboardDesktopTray";

    private static readonly JsonSerializerOptions JsonOptions = new()
    {
        WriteIndented = true
    };

    public static AppSettings Load()
    {
        var settings = ReadFile() ?? new AppSettings();

        // 从实际生效的 weasel.custom.yaml 同步一次当前皮肤与字体设置，保持状态一致
        WeaselSkinService.ReadCurrentIntoSettings(settings);
        return settings;
    }

    private static readonly object FileLock = new();
    private static string? _lastGoodJson;

    /// <summary>
    /// 读设置文件。偶尔被杀毒软件或备份程序占着读不出来时，用上一次读到的内容，
    /// 不能当成「没有设置」——那样下一次保存就会把配对和同步配置全部清掉。
    /// </summary>
    private static AppSettings? ReadFile()
    {
        lock (FileLock)
        {
            for (var attempt = 0; attempt < 3; attempt++)
            {
                try
                {
                    if (!File.Exists(Paths.SettingsFile)) return null;
                    var json = File.ReadAllText(Paths.SettingsFile, Encoding.UTF8);
                    var parsed = JsonSerializer.Deserialize<AppSettings>(json, JsonOptions);
                    if (parsed == null) break;
                    _lastGoodJson = json;
                    return parsed;
                }
                catch (JsonException)
                {
                    // 内容坏了：留一份给排查用，再回退
                    try { File.Copy(Paths.SettingsFile, Paths.SettingsFile + ".broken", overwrite: true); } catch { }
                    break;
                }
                catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
                {
                    Thread.Sleep(30);
                }
            }
            return _lastGoodJson == null ? null : JsonSerializer.Deserialize<AppSettings>(_lastGoodJson, JsonOptions);
        }
    }

    public static void Save(AppSettings settings)
    {
        var json = JsonSerializer.Serialize(settings, JsonOptions);
        lock (FileLock)
        {
            SafeFileReplacer.WriteTextAtomically(Paths.SettingsFile, json);
            _lastGoodJson = json;
        }
    }

    /// <summary>开机启动以注册表为准：安装包和这里改的是同一处</summary>
    public static bool IsAutoStartEnabled()
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(RunKeyPath);
            return key?.GetValue(RunValueName) is string v && v.Length > 0;
        }
        catch
        {
            return false;
        }
    }

    /// <summary>开关开机启动（登录后只驻留托盘，不弹窗口）；返回是否办成</summary>
    public static bool SetAutoStart(bool enabled)
    {
        try
        {
            using var key = Registry.CurrentUser.CreateSubKey(RunKeyPath, writable: true);
            if (!enabled)
            {
                key.DeleteValue(RunValueName, throwOnMissingValue: false);
                return true;
            }
            if (AutoStartCommand() is not { } cmd) return false;
            key.SetValue(RunValueName, cmd, RegistryValueKind.String);
            return true;
        }
        catch
        {
            return false;
        }
    }

    /// <summary>已经开着、但指向的程序不在了（换过安装位置）时改成当前这份；没开的不会被打开</summary>
    public static void RefreshAutoStartPath()
    {
        try
        {
            using var key = Registry.CurrentUser.OpenSubKey(RunKeyPath, writable: true);
            if (key?.GetValue(RunValueName) is not string old || AutoStartCommand() is not { } cmd || old == cmd) return;
            var end = old.StartsWith('"') ? old.IndexOf('"', 1) : -1;
            var oldExe = end > 0 ? old[1..end] : old;
            if (!File.Exists(oldExe)) key.SetValue(RunValueName, cmd, RegistryValueKind.String);
        }
        catch
        {
            // 忽略注册表受限场景
        }
    }

    private static string? AutoStartCommand()
    {
        var exe = Environment.ProcessPath;
        return string.IsNullOrWhiteSpace(exe) || exe.EndsWith("dotnet.exe", StringComparison.OrdinalIgnoreCase)
            ? null
            : $"\"{exe}\" --tray";
    }
}
