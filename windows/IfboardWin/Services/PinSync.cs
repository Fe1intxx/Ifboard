using System.IO;
using System.Security.Cryptography;

namespace IfboardWin.Services;

/// <summary>
/// 剪贴板面板里置顶的文字：加密存在本机（退出后还在），并在各设备之间同步。
/// 连着的手机直接互换；主同步方式的存储里也放一份（用配对码派生的钥匙加密），离线的设备上线后补上。
/// </summary>
public static class PinSync
{
    private const string RelPath = "_pins/pins.dat";

    private static string FilePath => Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "Ifboard", "clip-pins.dat");

    private static readonly object Lock = new();
    private static readonly SemaphoreSlim CloudGate = new(1, 1);
    private static PinDoc? _doc;
    /// <summary>上次和云端一致时：本机摘要 + 云端内容摘要</summary>
    private static (string Digest, string Sha) _seen;
    private static DateTime _lastCheckUtc = DateTime.MinValue;
    private static CancellationTokenSource? _pushCts;

    public static bool On => Features.ClipSyncActive() && ClipboardSyncService.IsPaired;

    public static PinDoc Doc { get { lock (Lock) return _doc ??= Load(); } }

    private static PinDoc Load()
    {
        try
        {
            if (File.Exists(FilePath))
                return PinDoc.Decode(ProtectedData.Unprotect(File.ReadAllBytes(FilePath), null, DataProtectionScope.CurrentUser)) ?? new PinDoc();
        }
        catch (Exception e) when (e is IOException or CryptographicException or UnauthorizedAccessException)
        {
            // 换了 Windows 账户等：解不开就当没有，会从其他设备补回来
        }
        return new PinDoc();
    }

    private static void Save(PinDoc doc)
    {
        _doc = doc;
        try
        {
            Directory.CreateDirectory(Path.GetDirectoryName(FilePath)!);
            var tmp = FilePath + ".tmp";
            File.WriteAllBytes(tmp, ProtectedData.Protect(doc.Encode(), null, DataProtectionScope.CurrentUser));
            File.Move(tmp, FilePath, true);
        }
        catch (Exception e) when (e is IOException or CryptographicException or UnauthorizedAccessException)
        {
            ClipboardSyncService.Log("pins save failed " + e.GetType().Name);
        }
    }

    private static long Now => DateTimeOffset.UtcNow.ToUnixTimeMilliseconds();

    /// <summary>启动时把上次置顶的放回剪贴板面板</summary>
    public static void Restore() => ClipHistory.ApplyPins(Doc);

    /// <summary>面板里置顶 / 取消 / 删除了一条文字</summary>
    public static void Record(string text, bool pinned, bool deleted = false)
    {
        lock (Lock)
        {
            var old = _doc ??= Load();
            var doc = pinned ? old.Pin(text, Now) : old.Unpin(text, deleted, Now);
            if (ReferenceEquals(doc, old)) return;
            Save(doc);
        }
        if (!On) return;
        var cts = new CancellationTokenSource();
        Interlocked.Exchange(ref _pushCts, cts)?.Cancel();
        _ = Task.Run(async () =>
        {
            try { await Task.Delay(1500, cts.Token); } // 连着置顶几条只发一次
            catch (OperationCanceledException) { return; }
            if (ClipboardSyncService.Current is { } svc) await svc.SendPinsAsync(null);
            await CloudAsync();
        });
    }

    /// <summary>并进别的设备的那一份；本机有变化时返回 true</summary>
    public static bool Merge(PinDoc remote)
    {
        PinDoc merged;
        lock (Lock)
        {
            var mine = _doc ??= Load();
            merged = PinDoc.Merge(mine, remote, Now);
            if (merged.Digest == mine.Digest) return false;
            Save(merged);
        }
        ClipHistory.ApplyPins(merged);
        ClipboardSyncService.Log($"pins merged, {merged.Live.Count()} pinned");
        return true;
    }

    /// <summary>检查一次云端；minGap 内检查过就跳过</summary>
    public static void Check(TimeSpan minGap)
    {
        if (!On) return;
        if (_seen.Digest != Doc.Digest && minGap > TimeSpan.FromSeconds(30)) minGap = TimeSpan.FromSeconds(30);
        if (DateTime.UtcNow - _lastCheckUtc < minGap) return;
        _ = Task.Run(CloudAsync);
    }

    private static async Task CloudAsync()
    {
        if (!On) return;
        await CloudGate.WaitAsync();
        try
        {
            _lastCheckUtc = DateTime.UtcNow;
            using var timeout = new CancellationTokenSource(TimeSpan.FromSeconds(60));
            var ct = timeout.Token;
            var opened = await WebDavService.OpenPrimaryStoreAsync(AppSettingsService.Load(), WebDavService.LoadConfig(), ct);
            if (opened is not { } o) return;
            using var cleanup = o.Cleanup;
            var cf = o.Store as CloudStore;
            if (cf != null) cf.Notice = "pins";
            // Cloudflare 的列表里就带着内容摘要：两边都没变就不用下载
            var sha = cf == null ? null : (await cf.EntryAsync(RelPath, ct))?.Sha256;
            if (sha != null && _seen == (Doc.Digest, sha)) return;
            var key = ClipboardSyncService.LoadKeys()?.Enc;
            if (key == null) return;
            var blob = await o.Store.GetWithMetaAsync(RelPath, ct);
            var remote = blob == null ? null : PinDoc.Decode(ClipSyncCrypto.Open(key, blob.Bytes));
            if (remote != null && Merge(remote) && ClipboardSyncService.Current is { } svc) await svc.SendPinsAsync(null);
            var mine = Doc;
            if (remote?.Digest != mine.Digest && (remote != null || mine.Items.Count > 0))
            {
                await o.Store.EnsureDirAsync("_pins", ct);
                await o.Store.PutAsync(RelPath, ClipSyncCrypto.Seal(key, mine.Encode()), "application/octet-stream", ct);
                ClipboardSyncService.Log($"pins uploaded, {mine.Live.Count()} pinned");
            }
            _seen = (mine.Digest, cf == null ? "" : (await cf.EntryAsync(RelPath, ct))?.Sha256 ?? "");
        }
        catch (Exception e)
        {
            ClipboardSyncService.Log($"pins cloud failed {e.GetType().Name}: {e.Message}");
        }
        finally
        {
            CloudGate.Release();
        }
    }
}
