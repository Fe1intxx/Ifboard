using System.Security.Cryptography;
using System.Text;
using System.Text.Encodings.Web;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace IfboardWin.Services;

/// <summary>
/// 剪贴板固定条目的同步文档。必须与安卓 PinDoc.kt、iOS PinDoc.swift 一致：
/// {"v":1,"items":{"&lt;键&gt;":{"t":"文字","p":true,"ts":毫秒},"&lt;键&gt;":{"p":false,"d":true,"ts":毫秒}}}，
/// 键 = SHA-256(文字 UTF-8) 的前 32 位小写十六进制。逐条取较新的一方，取消固定和删除也留下记号。
/// </summary>
public sealed class PinDoc
{
    /// <summary>Text：取消固定后不再保留；Deleted：不只是取消固定，而是删掉了</summary>
    public sealed record Record(string? Text, bool Pinned, bool Deleted, long Ts);

    /// <summary>太长的不同步（一般是整篇文章），只留在本机</summary>
    public const int MaxTextBytes = 64 * 1024;
    public const int MaxLive = 500;
    /// <summary>取消 / 删除的记号保留多久</summary>
    public const long TombstoneMs = 180L * 24 * 60 * 60 * 1000;

    public IReadOnlyDictionary<string, Record> Items { get; }

    public PinDoc(IReadOnlyDictionary<string, Record>? items = null) => Items = items ?? new Dictionary<string, Record>();

    private static string Sha(string s) => Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(s))).ToLowerInvariant();

    public static string Key(string text) => Sha(text)[..32];

    public static bool Syncable(string text) => text.Length > 0 && Encoding.UTF8.GetByteCount(text) <= MaxTextBytes;

    public IEnumerable<Record> Live => Items.Values.Where(r => r.Pinned);

    private PinDoc With(string key, Record r) => new(new Dictionary<string, Record>(Items) { [key] = r });

    public PinDoc Pin(string text, long nowMs)
    {
        if (!Syncable(text) || Live.Count() >= MaxLive) return this;
        var k = Key(text);
        return With(k, new Record(text, true, false, Math.Max(nowMs, (Items.GetValueOrDefault(k)?.Ts ?? 0) + 1)));
    }

    /// <summary>没固定过的不用记</summary>
    public PinDoc Unpin(string text, bool deleted, long nowMs)
    {
        var k = Key(text);
        return Items.GetValueOrDefault(k) is { Pinned: true } old
            ? With(k, new Record(null, false, deleted, Math.Max(nowMs, old.Ts + 1)))
            : this;
    }

    /// <summary>逐条取较新的；时间相同时固定优先。过期的记号顺便丢掉</summary>
    public static PinDoc Merge(PinDoc a, PinDoc b, long nowMs)
    {
        var o = new Dictionary<string, Record>(a.Items);
        foreach (var (k, rb) in b.Items)
        {
            if (!o.TryGetValue(k, out var ra) || rb.Ts > ra.Ts || (rb.Ts == ra.Ts && rb.Pinned && !ra.Pinned)) o[k] = rb;
        }
        return new PinDoc(o.Where(kv => kv.Value.Pinned || nowMs - kv.Value.Ts < TombstoneMs).ToDictionary());
    }

    private string? _digest;

    /// <summary>两台设备连上时先比这个，一样就不用再发整份</summary>
    public string Digest => _digest ??= Sha(string.Join("\n", Items.OrderBy(kv => kv.Key, StringComparer.Ordinal)
        .Select(kv => $"{kv.Key}|{(kv.Value.Pinned ? 1 : 0)}|{(kv.Value.Deleted ? 1 : 0)}|{kv.Value.Ts}")))[..16];

    private static readonly JsonSerializerOptions Plain = new() { Encoder = JavaScriptEncoder.UnsafeRelaxedJsonEscaping };

    public byte[] Encode()
    {
        var items = new JsonObject();
        foreach (var (k, r) in Items)
        {
            var o = new JsonObject();
            if (r.Text != null) o["t"] = r.Text;
            o["p"] = r.Pinned;
            if (r.Deleted) o["d"] = true;
            o["ts"] = r.Ts;
            items[k] = o;
        }
        return Encoding.UTF8.GetBytes(new JsonObject { ["v"] = 1, ["items"] = items }.ToJsonString(Plain));
    }

    public static PinDoc? Decode(byte[]? bytes)
    {
        if (bytes == null) return null;
        try
        {
            if (JsonNode.Parse(bytes)?["items"] is not JsonObject items) return null;
            var o = new Dictionary<string, Record>();
            foreach (var (k, v) in items)
            {
                if (v is not JsonObject r || r["p"] is not JsonValue p || !p.TryGetValue<bool>(out var pinned) ||
                    r["ts"] is not JsonValue t || !t.TryGetValue<long>(out var ts)) continue;
                var text = r["t"] is JsonValue tv && tv.TryGetValue<string>(out var s) ? s : null;
                // 固定着却没有文字的是坏数据
                if (pinned && string.IsNullOrEmpty(text)) continue;
                o[k] = new Record(text, pinned, r["d"] is JsonValue d && d.TryGetValue<bool>(out var del) && del, ts);
            }
            return new PinDoc(o);
        }
        catch (Exception e) when (e is JsonException or InvalidOperationException)
        {
            return null;
        }
    }
}
