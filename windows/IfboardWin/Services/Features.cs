using System.IO;
using IfboardWin.Models;

namespace IfboardWin.Services;

/// <summary>
/// 功能可用状态：关闭或尚未配置的功能，在主界面、托盘菜单、任务栏跳转列表和系统「发送到」里都不出现。
/// 遵循三端共同规格 B（同步总开关 ifb_feature_sync + 剪贴板总开关 clipboard_enable + 文件传输从属同步总开关）。
/// </summary>
public static class Features
{
    public const string SendToShortcutName = "Ifboard 手机.lnk";

    /// <summary>同步总开关（ifb_feature_sync）</summary>
    public static bool SyncEnabled(AppSettings? settings = null) =>
        (settings ?? AppSettingsService.Load()).SyncFeatureEnabled;

    /// <summary>剪贴板总开关（clipboard_enable）</summary>
    public static bool ClipboardEnabled(AppSettings? settings = null) =>
        (settings ?? AppSettingsService.Load()).ClipboardFeatureEnabled;

    /// <summary>文件传输开关：从属于同步总开关</summary>
    public static bool TransferEnabled(AppSettings? settings = null)
    {
        var s = settings ?? AppSettingsService.Load();
        return s.SyncFeatureEnabled && s.FileTransferEnabled;
    }

    /// <summary>文件传输可用：同步与文件传输都开着，而且已经完成配对</summary>
    public static bool TransferAvailable(AppSettings? settings = null)
    {
        var s = settings ?? AppSettingsService.Load();
        return TransferEnabled(s) && ClipboardSyncService.IsPairedIn(s);
    }

    /// <summary>剪贴板同步入口可用：同步总开关与剪贴板总开关都开着，且已配对</summary>
    public static bool ClipSyncAvailable(AppSettings? settings = null)
    {
        var s = settings ?? AppSettingsService.Load();
        return s.SyncFeatureEnabled && s.ClipboardFeatureEnabled && ClipboardSyncService.IsPairedIn(s);
    }

    /// <summary>剪贴板同步实际运行：同步总开关、剪贴板总开关、剪贴板同步开关均开启且已配对</summary>
    public static bool ClipSyncActive(AppSettings? settings = null)
    {
        var s = settings ?? AppSettingsService.Load();
        return s.SyncFeatureEnabled && s.ClipboardFeatureEnabled && s.ClipboardSyncEnabled && ClipboardSyncService.IsPairedIn(s);
    }

    /// <summary>
    /// 要不要运行加密连接（ClipboardSyncService）：剪贴板同步和文件传输走同一条连接，
    /// 任何一个在用就得开着；只开文件传输时剪贴板内容不会收发。
    /// </summary>
    public static bool ConnectionNeeded(AppSettings? settings = null)
    {
        var s = settings ?? AppSettingsService.Load();
        return ClipSyncActive(s) || TransferAvailable(s);
    }

    /// <summary>剪贴板面板（Alt+V）可用：仅在剪贴板总开关开启时出现（同步关掉后仍可看本机剪贴板，只是同步按钮消失）</summary>
    public static bool ClipPanelAvailable(AppSettings? settings = null) =>
        ClipboardEnabled(settings);

    /// <summary>剪贴板面板里的「立即同步」按钮是否显示</summary>
    public static bool ClipPanelSyncButtonVisible(AppSettings? settings = null) =>
        ClipSyncActive(settings);

    /// <summary>词库/设置同步可用：同步总开关开着，且当前主同步或备用同步至少配好了一个云渠道</summary>
    public static bool DictSyncAvailable(AppSettings? settings = null, WebDavConfig? cfg = null)
    {
        var s = settings ?? AppSettingsService.Load();
        return s.SyncFeatureEnabled && WebDavService.IsAnySyncConfigured(cfg, s);
    }

    /// <summary>
    /// 同步资源管理器右键「发送到 → Ifboard 手机」快捷方式：
    /// · 文件传输可用且从安装目录运行时确保存在；
    /// · 文件传输关闭、同步总开关关闭或未配对时移除快捷方式。
    /// 开发构建不主动创建快捷方式。
    /// </summary>
    public static void SyncSendToShortcut(AppSettings? settings = null, bool allowRemoveOutsideInstallDir = false)
    {
        try
        {
            var sendTo = Environment.GetFolderPath(Environment.SpecialFolder.SendTo);
            if (string.IsNullOrEmpty(sendTo)) return;
            var lnk = Path.Combine(sendTo, SendToShortcutName);

            var exe = Environment.ProcessPath;
            // 装到别的盘也算：安装包会在程序旁边放卸载程序和安装脚本，开发构建没有
            var exeDir = Path.GetDirectoryName(exe);
            var inInstallDir = !string.IsNullOrEmpty(exeDir) &&
                               (File.Exists(Path.Combine(exeDir, "unins000.exe")) ||
                                File.Exists(Path.Combine(exeDir, "scripts", "post-install.ps1")));

            if (!TransferAvailable(settings))
            {
                if ((inInstallDir || allowRemoveOutsideInstallDir) && File.Exists(lnk))
                    File.Delete(lnk);
                return;
            }

            if (!inInstallDir || File.Exists(lnk)) return;
            var shellType = Type.GetTypeFromProgID("WScript.Shell");
            if (shellType == null) return;
            dynamic shell = Activator.CreateInstance(shellType)!;
            dynamic sc = shell.CreateShortcut(lnk);
            sc.TargetPath = exe;
            sc.Arguments = "--send";
            sc.IconLocation = exe + ",0";
            sc.Description = "把文件加密发送到手机（Ifboard）";
            sc.Save();
        }
        catch
        {
            // 快捷方式受限时静默忽略，不影响其他功能
        }
    }
}
