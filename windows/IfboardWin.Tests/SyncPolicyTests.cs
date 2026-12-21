using IfboardWin.Models;
using IfboardWin.Services;
using Xunit;

namespace IfboardWin.Tests;

public class SyncPolicyTests
{
    [Fact]
    public void LegacyPrimaryMethodInferenceMatchesSpecOrder()
    {
        var dav = new WebDavConfig { Url = WebDavConfig.KoofrUrl, User = "u@example.com", Password = "secret" };
        var emptyDav = new WebDavConfig();

        // 1. 有中转地址且已配对 → cloudflare
        var s1 = new AppSettings { RelayUrl = "https://relay.example.workers.dev" };
        Assert.Equal(SyncPolicy.MethodCloudflare, SyncPolicy.ResolvePrimaryMethod(s1, dav, isPaired: true, oneDriveLoggedIn: true));

        // 未配对时不推断为 cloudflare，继续向下推断 WebDAV
        Assert.Equal(SyncPolicy.MethodWebDav, SyncPolicy.ResolvePrimaryMethod(s1, dav, isPaired: false, oneDriveLoggedIn: true));

        // 2. WebDAV 配好 → webdav
        var s2 = new AppSettings();
        Assert.Equal(SyncPolicy.MethodWebDav, SyncPolicy.ResolvePrimaryMethod(s2, dav, isPaired: true, oneDriveLoggedIn: true));

        // 3. OneDrive 已登录 → onedrive
        Assert.Equal(SyncPolicy.MethodOneDrive, SyncPolicy.ResolvePrimaryMethod(s2, emptyDav, isPaired: false, oneDriveLoggedIn: true));

        // 4. 否则 → lan
        Assert.Equal(SyncPolicy.MethodLan, SyncPolicy.ResolvePrimaryMethod(s2, emptyDav, isPaired: false, oneDriveLoggedIn: false));
    }

    [Fact]
    public void SwitchingMethodKeepsOtherConfigsAndGatesRelayUrl()
    {
        var dav = new WebDavConfig { Url = WebDavConfig.KoofrUrl, User = "u@example.com", Password = "secret" };
        var s = new AppSettings
        {
            SyncMethod = SyncPolicy.MethodWebDav,
            RelayUrl = "https://relay.example.workers.dev",
            SyncFeatureEnabled = true
        };

        // 切到 WebDAV 后，RelayUrl 仍在设置里保留，但不再作为 Cloudflare 生效
        Assert.Equal(SyncPolicy.MethodWebDav, SyncPolicy.ResolvePrimaryMethod(s, dav, isPaired: true, oneDriveLoggedIn: true));
        Assert.False(SyncPolicy.IsCloudflareRelayActive(s, dav, isPaired: true, oneDriveLoggedIn: true));
        Assert.Equal("https://relay.example.workers.dev", s.RelayUrl);

        // 切回 Cloudflare 后立即恢复生效
        s.SyncMethod = SyncPolicy.MethodCloudflare;
        Assert.True(SyncPolicy.IsCloudflareRelayActive(s, dav, isPaired: true, oneDriveLoggedIn: true));

        // 关掉同步总开关后中转立即失效
        s.SyncFeatureEnabled = false;
        Assert.False(SyncPolicy.IsCloudflareRelayActive(s, dav, isPaired: true, oneDriveLoggedIn: true));
    }

    [Fact]
    public void BackupMethodNeverEqualsPrimaryAndInfersLegacyWebDav()
    {
        var dav = new WebDavConfig { Url = WebDavConfig.KoofrUrl, User = "u", Password = "p" };
        var legacyCf = new AppSettings { RelayUrl = "https://relay.example.workers.dev" };
        Assert.Equal(SyncPolicy.BackupWebDav, SyncPolicy.ResolveBackupMethod(legacyCf, dav, isPaired: true, oneDriveLoggedIn: false));

        var sameAsPrimary = new AppSettings { SyncMethod = SyncPolicy.MethodWebDav, SyncBackup = SyncPolicy.BackupWebDav };
        Assert.Equal(SyncPolicy.BackupNone, SyncPolicy.ResolveBackupMethod(sameAsPrimary, dav, isPaired: true, oneDriveLoggedIn: true));

        var odBackup = new AppSettings { SyncMethod = SyncPolicy.MethodWebDav, SyncBackup = SyncPolicy.BackupOneDrive };
        Assert.Equal(SyncPolicy.BackupOneDrive, SyncPolicy.ResolveBackupMethod(odBackup, dav, isPaired: true, oneDriveLoggedIn: true));
    }

    [Theory]
    [InlineData("https://app.koofr.net/dav/Koofr", true, false)]
    [InlineData("https://dav.jianguoyun.com/dav/", true, false)]
    [InlineData("https://nas.example.com:8443/remote.php/dav/files/alice/", true, false)]
    [InlineData("http://192.168.1.100:5005/dav", true, true)]
    [InlineData("http://10.0.0.5/webdav", true, true)]
    [InlineData("http://172.16.0.10:8080/dav", true, true)]
    [InlineData("http://localhost:8080/dav", true, true)]
    [InlineData("http://127.0.0.1:8080/dav", true, true)]
    [InlineData("http://nas.local/dav", true, true)]
    [InlineData("http://example.com/dav", false, false)]
    [InlineData("http://8.8.8.8/dav", false, false)]
    [InlineData("ftp://nas.local/dav", false, false)]
    [InlineData("https://user:pass@dav.example.com/dav", false, false)]
    [InlineData("", false, false)]
    public void ValidateWebDavUrlEnforcesHttpsAndLanHttpWarning(string url, bool expectedValid, bool expectedWarn)
    {
        var res = SyncPolicy.ValidateWebDavUrl(url);
        Assert.Equal(expectedValid, res.IsValid);
        Assert.Equal(expectedWarn, res.IsPlaintextLanWarning);
    }

    [Fact]
    public void AutoSyncIntervalAndMeteredNetworkRules()
    {
        var s = new AppSettings
        {
            SyncFeatureEnabled = true,
            AutoSyncDaily = true,
            AutoSyncMode = SyncPolicy.AutoModeInterval,
            AutoSyncIntervalMin = 60,
            AutoSyncWifiOnly = true,
            LastSyncAppVersion = "1.6.0.0"
        };
        var now = new DateTimeOffset(2026, 12, 20, 12, 0, 0, TimeSpan.FromHours(8));
        var last50Min = now.AddMinutes(-50).ToUnixTimeMilliseconds();
        var last70Min = now.AddMinutes(-70).ToUnixTimeMilliseconds();

        Assert.False(SyncPolicy.ShouldAutoSync(s, last50Min, now, isMeteredNetwork: false, "1.6.0.0"));
        Assert.True(SyncPolicy.ShouldAutoSync(s, last70Min, now, isMeteredNetwork: false, "1.6.0.0"));
        // 按流量计费网络跳过
        Assert.False(SyncPolicy.ShouldAutoSync(s, last70Min, now, isMeteredNetwork: true, "1.6.0.0"));
        // 导入备份后等待用户确认时暂停自动同步
        s.PendingRestoreSyncChoice = true;
        Assert.False(SyncPolicy.ShouldAutoSync(s, last70Min, now, isMeteredNetwork: false, "1.6.0.0"));
        s.PendingRestoreSyncChoice = false;
        // 同步总开关关闭时不同步
        s.SyncFeatureEnabled = false;
        Assert.False(SyncPolicy.ShouldAutoSync(s, last70Min, now, isMeteredNetwork: false, "1.6.0.0"));
    }

    [Fact]
    public void AutoSyncFixedTimesCatchesUpOnceAndNeverRepeats()
    {
        var (ok, _, norm, _) = SyncPolicy.ParseAndValidateTimes("21:00, 9:00, 09:00, 13:30");
        Assert.True(ok);
        Assert.Equal("09:00,13:30,21:00", norm);

        // 超过 6 个时间报错
        Assert.False(SyncPolicy.ParseAndValidateTimes("08:00,09:00,10:00,11:00,12:00,13:00,14:00").Ok);

        var s = new AppSettings
        {
            SyncFeatureEnabled = true,
            AutoSyncDaily = true,
            AutoSyncMode = SyncPolicy.AutoModeTimes,
            AutoSyncTimes = norm,
            LastSyncAppVersion = "1.6.0.0"
        };

        var tz = TimeSpan.FromHours(8);
        var now1500 = new DateTimeOffset(2026, 12, 20, 15, 0, 0, tz);
        // 上次同步在昨天 22:00，错过了今天 09:00 和 13:30 → 应补同步一次
        var lastYesterday = new DateTimeOffset(2026, 12, 19, 22, 0, 0, tz).ToUnixTimeMilliseconds();
        Assert.True(SyncPolicy.ShouldAutoSync(s, lastYesterday, now1500, false, "1.6.0.0"));

        // 15:00 补完一次后，15:05 再次检查不会重复补同步（等待下一个 21:00）
        var lastJustNow = now1500.ToUnixTimeMilliseconds();
        Assert.False(SyncPolicy.ShouldAutoSync(s, lastJustNow, now1500.AddMinutes(5), false, "1.6.0.0"));
        // 到了 21:01 又触发
        Assert.True(SyncPolicy.ShouldAutoSync(s, lastJustNow, new DateTimeOffset(2026, 12, 20, 21, 1, 0, tz), false, "1.6.0.0"));
    }

    [Fact]
    public void FeatureMasterSwitchesGateAllDependentEntries()
    {
        var syncOff = new AppSettings { SyncFeatureEnabled = false, ClipboardFeatureEnabled = true, ClipboardSyncEnabled = true, FileTransferEnabled = true };
        Assert.False(Features.SyncEnabled(syncOff));
        Assert.False(Features.TransferEnabled(syncOff));
        Assert.False(Features.ClipSyncAvailable(syncOff));
        Assert.False(Features.ClipSyncActive(syncOff));
        Assert.False(Features.ClipPanelSyncButtonVisible(syncOff));
        Assert.True(Features.ClipPanelAvailable(syncOff)); // 本地剪贴板仍开着，只是同步按钮消失

        var clipOff = new AppSettings { SyncFeatureEnabled = true, ClipboardFeatureEnabled = false, ClipboardSyncEnabled = true, FileTransferEnabled = true };
        Assert.False(Features.ClipboardEnabled(clipOff));
        Assert.False(Features.ClipPanelAvailable(clipOff));
        Assert.False(Features.ClipSyncAvailable(clipOff));
        Assert.False(Features.ClipSyncActive(clipOff));
        Assert.True(Features.TransferEnabled(clipOff));
    }
}
