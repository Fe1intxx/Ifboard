using IfboardWin.Models;
using IfboardWin.Services;
using Xunit;

namespace IfboardWin.Tests;

public class SyncFallbackTests
{
    private static readonly SyncResult DummyCloud = new(1, 0, ["Phone"], Via: "Cloudflare");
    private static readonly SyncResult DummyWebDav = new(1, 2, ["Phone"], Via: "WebDAV");
    private static readonly SyncResult DummyOneDrive = new(2, 1, ["Phone"], Via: "OneDrive");

    [Fact]
    public async Task PrimarySucceedsWithoutBackupWhenWithinSevenDays()
    {
        var now = 10_000_000_000L;
        var lastBackup = now - 2L * 24 * 60 * 60 * 1000;
        var backupCalls = 0;
        string? savedVia = null;
        var savedBackupTs = lastBackup;

        var res = await WebDavService.ExecuteWithFallbackAsync(
            hasPrimary: true,
            hasBackup: true,
            lastBackupUnixMs: lastBackup,
            nowUnixMs: now,
            runPrimary: _ => Task.FromResult(DummyCloud),
            runBackup: _ => { backupCalls++; return Task.FromResult(DummyWebDav); },
            setLastVia: v => savedVia = v,
            setLastBackupUnixMs: ts => savedBackupTs = ts);

        Assert.Equal("Cloudflare", res.Via);
        Assert.Equal("Cloudflare", savedVia);
        Assert.Equal(0, backupCalls);
        Assert.Equal(lastBackup, savedBackupTs);
    }

    [Fact]
    public async Task PrimarySucceedsAndTriggersWeeklyBackupAfterSevenDays()
    {
        var now = 10_000_000_000L;
        var lastBackup = now - WebDavService.BackupIntervalMs - 1000;
        var backupCalls = 0;
        string? savedVia = null;
        var savedBackupTs = lastBackup;

        var res = await WebDavService.ExecuteWithFallbackAsync(
            hasPrimary: true,
            hasBackup: true,
            lastBackupUnixMs: lastBackup,
            nowUnixMs: now,
            runPrimary: _ => Task.FromResult(DummyCloud),
            runBackup: _ => { backupCalls++; return Task.FromResult(DummyWebDav); },
            setLastVia: v => savedVia = v,
            setLastBackupUnixMs: ts => savedBackupTs = ts);

        Assert.Equal("Cloudflare", res.Via);
        Assert.Equal("Cloudflare", savedVia);
        Assert.Equal(1, backupCalls);
        Assert.Equal(now, savedBackupTs);
    }

    [Fact]
    public async Task PrimaryFailureFallsBackToBackupWhenConfigured()
    {
        var now = 10_000_000_000L;
        var backupCalls = 0;
        string? savedVia = null;
        long savedBackupTs = 0;

        var res = await WebDavService.ExecuteWithFallbackAsync(
            hasPrimary: true,
            hasBackup: true,
            lastBackupUnixMs: 0,
            nowUnixMs: now,
            runPrimary: _ => Task.FromException<SyncResult>(new InvalidOperationException("cf down")),
            runBackup: _ => { backupCalls++; return Task.FromResult(DummyWebDav); },
            setLastVia: v => savedVia = v,
            setLastBackupUnixMs: ts => savedBackupTs = ts);

        Assert.Equal("备用 WebDAV", res.Via);
        Assert.Equal("备用 WebDAV", savedVia);
        Assert.Equal(1, backupCalls);
        Assert.Equal(now, savedBackupTs);
    }

    [Fact]
    public async Task PrimaryFailureThrowsWhenNoBackupConfigured()
    {
        await Assert.ThrowsAsync<InvalidOperationException>(() =>
            WebDavService.ExecuteWithFallbackAsync(
                hasPrimary: true,
                hasBackup: false,
                lastBackupUnixMs: 0,
                nowUnixMs: 1000,
                runPrimary: _ => Task.FromException<SyncResult>(new InvalidOperationException("cf down")),
                runBackup: _ => Task.FromResult(DummyWebDav),
                setLastVia: _ => { },
                setLastBackupUnixMs: _ => { }));
    }

    [Fact]
    public async Task CancellationDoesNotTriggerBackupFallback()
    {
        using var cts = new CancellationTokenSource();
        cts.Cancel();
        var backupCalls = 0;

        await Assert.ThrowsAsync<OperationCanceledException>(() =>
            WebDavService.ExecuteWithFallbackAsync(
                hasPrimary: true,
                hasBackup: true,
                lastBackupUnixMs: 0,
                nowUnixMs: 1000,
                runPrimary: ct => { ct.ThrowIfCancellationRequested(); return Task.FromResult(DummyCloud); },
                runBackup: _ => { backupCalls++; return Task.FromResult(DummyWebDav); },
                setLastVia: _ => { },
                setLastBackupUnixMs: _ => { },
                ct: cts.Token));

        Assert.Equal(0, backupCalls);
    }

    [Fact]
    public async Task LightSyncFallsBackOnErrorButNotOnCancel()
    {
        var fallback = await WebDavService.ExecuteLightWithFallbackAsync(
            hasPrimary: true,
            hasBackup: true,
            runPrimary: _ => Task.FromException<string>(new InvalidOperationException("net err")),
            runBackup: _ => Task.FromResult("dav-ok"));
        Assert.Equal("dav-ok", fallback);

        using var cts = new CancellationTokenSource();
        cts.Cancel();
        var backupCalls = 0;
        await Assert.ThrowsAsync<OperationCanceledException>(() =>
            WebDavService.ExecuteLightWithFallbackAsync(
                hasPrimary: true,
                hasBackup: true,
                runPrimary: ct => { ct.ThrowIfCancellationRequested(); return Task.FromResult("cf"); },
                runBackup: _ => { backupCalls++; return Task.FromResult("dav"); },
                ct: cts.Token));
        Assert.Equal(0, backupCalls);
    }

    [Fact]
    public async Task WeeklyBackupFailureDoesNotFailPrimarySync()
    {
        var now = 10_000_000_000L;
        var lastBackup = now - WebDavService.BackupIntervalMs - 5000;
        string? savedVia = null;
        var savedBackupTs = lastBackup;

        var res = await WebDavService.ExecuteWithFallbackAsync(
            hasPrimary: true,
            hasBackup: true,
            lastBackupUnixMs: lastBackup,
            nowUnixMs: now,
            runPrimary: _ => Task.FromResult(DummyCloud),
            runBackup: _ => Task.FromException<SyncResult>(new InvalidOperationException("dav down")),
            setLastVia: v => savedVia = v,
            setLastBackupUnixMs: ts => savedBackupTs = ts);

        Assert.Equal("Cloudflare", res.Via);
        Assert.Equal("Cloudflare", savedVia);
        Assert.Equal(lastBackup, savedBackupTs);
    }

    [Fact]
    public async Task WebDavOnlyMarksViaAsNetdisk()
    {
        var now = 10_000_000_000L;
        string? savedVia = null;
        long savedBackupTs = 0;

        var res = await WebDavService.ExecuteWithFallbackAsync(
            hasPrimary: false,
            hasBackup: true,
            lastBackupUnixMs: 0,
            nowUnixMs: now,
            runPrimary: _ => throw new InvalidOperationException("should not run primary"),
            runBackup: _ => Task.FromResult(DummyWebDav),
            setLastVia: v => savedVia = v,
            setLastBackupUnixMs: ts => savedBackupTs = ts);

        Assert.Equal("WebDAV", res.Via);
        Assert.Equal("WebDAV", savedVia);
        Assert.Equal(now, savedBackupTs);
    }

    [Fact]
    public async Task OneDrivePrimaryFallsBackToBackupWebDav()
    {
        var now = 20_000_000_000L;
        string? savedVia = null;
        long savedBackupTs = 0;

        var res = await WebDavService.ExecuteWithFallbackAsync(
            hasPrimary: true,
            hasBackup: true,
            lastBackupUnixMs: 0,
            nowUnixMs: now,
            runPrimary: _ => Task.FromException<SyncResult>(new InvalidOperationException("od down")),
            runBackup: _ => Task.FromResult(DummyWebDav),
            setLastVia: v => savedVia = v,
            setLastBackupUnixMs: ts => savedBackupTs = ts,
            primaryVia: "OneDrive",
            backupVia: "WebDAV",
            backupFallbackVia: "备用 WebDAV");

        Assert.Equal("备用 WebDAV", res.Via);
        Assert.Equal("备用 WebDAV", savedVia);
        Assert.Equal(now, savedBackupTs);
    }

    [Fact]
    public async Task WebDavPrimaryFallsBackToBackupOneDrive()
    {
        var now = 20_000_000_000L;
        string? savedVia = null;
        long savedBackupTs = 0;

        var res = await WebDavService.ExecuteWithFallbackAsync(
            hasPrimary: true,
            hasBackup: true,
            lastBackupUnixMs: 0,
            nowUnixMs: now,
            runPrimary: _ => Task.FromException<SyncResult>(new InvalidOperationException("dav down")),
            runBackup: _ => Task.FromResult(DummyOneDrive),
            setLastVia: v => savedVia = v,
            setLastBackupUnixMs: ts => savedBackupTs = ts,
            primaryVia: "WebDAV",
            backupVia: "OneDrive",
            backupFallbackVia: "备用 OneDrive");

        Assert.Equal("备用 OneDrive", res.Via);
        Assert.Equal("备用 OneDrive", savedVia);
        Assert.Equal(now, savedBackupTs);
    }
}
