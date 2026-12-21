namespace IfboardWin.Services;

/// <summary>
/// OneDrive 词库/设置/备份存储抽象（供 OneDriveRemoteStore 与单元测试共用）。
/// 所有路径相对于 OneDrive 应用文件夹（approot）。
/// </summary>
public interface IOneDriveStoreClient
{
    public sealed record Entry(string Id, string Name, bool IsFolder, long Size, long LastModifiedMs);

    Task<IReadOnlyList<Entry>> ListEntriesAsync(string folderPath, CancellationToken ct);
    Task<(byte[] Bytes, long LastModifiedMs)?> DownloadPathWithMetaAsync(string filePath, CancellationToken ct);
    Task UploadAsync(string filePath, byte[] data, CancellationToken ct);
    Task EnsureFolderPathAsync(string folderPath, CancellationToken ct);
    Task DeletePathAsync(string path, CancellationToken ct);
}

/// <summary>
/// OneDrive 主同步 / 备用同步存储适配器：
/// 将词库、触摸习惯、设置与备份存到 approot 下的 Ifboard/ 目录，
/// 目录结构与 WebDAV 完全一致：
///   Ifboard/&lt;installation_id&gt;/*.userdb.txt
///   Ifboard/_touch_model/touch_model.json
///   Ifboard/_settings/windows/...
///   Ifboard/_settings/shared/...
///   Ifboard/_backups/...
/// </summary>
public sealed class OneDriveRemoteStore : SettingsSyncEngine.IRemoteStore
{
    public const string RootFolder = "Ifboard";

    private readonly IOneDriveStoreClient _client;

    public OneDriveRemoteStore(IOneDriveStoreClient client)
    {
        _client = client;
    }

    internal static string FullPath(string relPath)
    {
        var clean = (relPath ?? "").Trim().Trim('/');
        return clean.Length == 0 ? RootFolder : $"{RootFolder}/{clean}";
    }

    public Task EnsureDirAsync(string relPath, CancellationToken ct) =>
        _client.EnsureFolderPathAsync(FullPath(relPath), ct);

    public async Task<SettingsSyncEngine.RemoteBlob?> GetWithMetaAsync(string relPath, CancellationToken ct)
    {
        var res = await _client.DownloadPathWithMetaAsync(FullPath(relPath), ct);
        return res is { } hit ? new SettingsSyncEngine.RemoteBlob(hit.Bytes, hit.LastModifiedMs) : null;
    }

    public Task PutAsync(string relPath, byte[] bytes, string contentType, CancellationToken ct) =>
        _client.UploadAsync(FullPath(relPath), bytes, ct);

    public async Task<IReadOnlyList<string>> ListNamesAsync(string relPath, CancellationToken ct)
    {
        var entries = await _client.ListEntriesAsync(FullPath(relPath), ct);
        return entries.Where(e => !e.IsFolder).Select(e => e.Name).ToList();
    }

    public async Task<IReadOnlyList<string>> ListDirsAsync(string relPath, CancellationToken ct)
    {
        var entries = await _client.ListEntriesAsync(FullPath(relPath), ct);
        return entries.Where(e => e.IsFolder).Select(e => e.Name).ToList();
    }

    public Task DeleteAsync(string relPath, CancellationToken ct) =>
        _client.DeletePathAsync(FullPath(relPath), ct);
}
