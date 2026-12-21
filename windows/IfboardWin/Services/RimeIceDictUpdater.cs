using System.IO;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;

namespace IfboardWin.Services;

/// <summary>
/// 雾凇词库更新（与安卓 RimeIceDict.kt 同一套做法）：
/// 看上游最近一次改动词典的提交，逐个比对内容摘要，只下载有变化的词典；
/// 下载后核对摘要，再一起替换，任何一步失败都换回原来的。不碰 *.custom.yaml、短语和学过的词。
/// 上游的正式发布常常落后好几个月，所以不看 Release，否则会把新词库换成旧的。
/// </summary>
public static class RimeIceDictUpdater
{
    private const string Repo = "iDvel/rime-ice";
    internal const string CommitApi = "https://api.github.com/repos/" + Repo + "/commits?path=cn_dicts&per_page=1";
    internal const string TreeApi = "https://api.github.com/repos/" + Repo + "/git/trees/";

    internal static readonly string[] DictFiles =
        ["8105.dict.yaml", "41448.dict.yaml", "base.dict.yaml", "ext.dict.yaml", "tencent.dict.yaml", "others.dict.yaml"];

    public sealed record RemoteFile(string Name, long SizeBytes, string GitSha1);

    /// <param name="TagName">词典最后一次改动的日期</param>
    /// <param name="Commit">对应的提交</param>
    /// <param name="Files">内容和本机不一样、需要下载的词典；空的就是已经最新</param>
    public sealed record RemoteRelease(string TagName, string Commit, IReadOnlyList<RemoteFile> Files)
    {
        public long TotalBytes => Files.Sum(f => f.SizeBytes);
    }

    private static HttpClient NewClient(TimeSpan timeout)
    {
        var http = new HttpClient { Timeout = timeout };
        http.DefaultRequestHeaders.UserAgent.ParseAdd(Paths.UserAgent);
        return http;
    }

    public static async Task<RemoteRelease> CheckUpdateAsync(HttpClient? httpClient = null, CancellationToken ct = default, string? rimeDir = null)
    {
        var cnDir = Path.Combine(rimeDir ?? Paths.RimeUserDir, "cn_dicts");
        // 若上次更新中途被杀留下 .ifbold / .ifbtmp，先自动恢复再核对摘要
        SafeFileReplacer.RecoverDirectory(cnDir);

        using var owned = httpClient == null ? NewClient(TimeSpan.FromSeconds(20)) : null;
        var http = httpClient ?? owned!;
        using var commits = JsonDocument.Parse(await http.GetStringAsync(CommitApi, ct));
        var head = commits.RootElement[0];
        var sha = head.GetProperty("sha").GetString()!;
        var date = head.GetProperty("commit").GetProperty("committer").GetProperty("date").GetString() ?? "";
        using var tree = JsonDocument.Parse(await http.GetStringAsync(TreeApi + sha + "?recursive=1", ct));
        var changed = new List<RemoteFile>();
        foreach (var item in tree.RootElement.GetProperty("tree").EnumerateArray())
        {
            var path = item.GetProperty("path").GetString() ?? "";
            if (!path.StartsWith("cn_dicts/", StringComparison.Ordinal)) continue;
            var name = path["cn_dicts/".Length..];
            if (!DictFiles.Contains(name)) continue;
            var file = new RemoteFile(name, item.GetProperty("size").GetInt64(), item.GetProperty("sha").GetString()!);
            if (!await MatchesAsync(Path.Combine(cnDir, name), file, ct)) changed.Add(file);
        }
        return new RemoteRelease(date.Length >= 10 ? date[..10] : sha[..7], sha, changed);
    }

    public static bool HasUpdateAvailable(RemoteRelease remote) => remote.Files.Count > 0;

    private static async Task<bool> MatchesAsync(string path, RemoteFile file, CancellationToken ct)
    {
        var info = new FileInfo(path);
        return info.Exists && info.Length == file.SizeBytes &&
               (await GitSha1Async(path, ct)).Equals(file.GitSha1, StringComparison.OrdinalIgnoreCase);
    }

    /// <summary>Git 给文件算的摘要：sha1("blob 长度\0" + 内容)</summary>
    internal static async Task<string> GitSha1Async(string path, CancellationToken ct = default)
    {
        using var sha = IncrementalHash.CreateHash(HashAlgorithmName.SHA1);
        await using var fs = File.OpenRead(path);
        sha.AppendData(Encoding.ASCII.GetBytes($"blob {fs.Length}\0"));
        var buf = new byte[256 * 1024];
        int n;
        while ((n = await fs.ReadAsync(buf, ct)) > 0) sha.AppendData(buf, 0, n);
        return Convert.ToHexString(sha.GetHashAndReset()).ToLowerInvariant();
    }

    public static Task UpdateFromReleaseAsync(
        RemoteRelease remote,
        IProgress<string>? progress = null,
        HttpClient? httpClient = null,
        string? rimeDir = null,
        bool deployAfter = true,
        CancellationToken ct = default) =>
        UpdateFromReleaseCoreAsync(remote, progress, httpClient, rimeDir, deployAfter, SafeFileReplacer.DefaultReadStallTimeoutMs, null, ct);

    internal static async Task UpdateFromReleaseCoreAsync(
        RemoteRelease remote,
        IProgress<string>? progress,
        HttpClient? httpClient,
        string? rimeDir,
        bool deployAfter,
        int readStallTimeoutMs,
        Action<string>? beforeMoveTarget,
        CancellationToken ct)
    {
        var targetRime = rimeDir ?? Paths.RimeUserDir;
        var cnDir = Path.Combine(targetRime, "cn_dicts");
        Directory.CreateDirectory(cnDir);
        // 启动更新前自动识别并处理上次中途被杀残留的 .ifbold / .ifbtmp
        SafeFileReplacer.RecoverDirectory(cnDir);
        if (remote.Files.Count == 0) return;

        var staging = Path.Combine(Path.GetTempPath(), $"ifb-rimeice-{Guid.NewGuid():N}");
        Directory.CreateDirectory(staging);
        // 每次读取正文单独做 30 秒无新数据超时，不使用固定总时长掐断慢速下载
        using var owned = httpClient == null ? NewClient(Timeout.InfiniteTimeSpan) : null;
        var http = httpClient ?? owned!;
        try
        {
            for (var i = 0; i < remote.Files.Count; i++)
            {
                ct.ThrowIfCancellationRequested();
                progress?.Report($"正在下载雾凇词库（{i + 1} / {remote.Files.Count}）…");
                await DownloadAsync(http, remote.Commit, remote.Files[i], Path.Combine(staging, remote.Files[i].Name), readStallTimeoutMs, ct);
            }

            progress?.Report("正在替换词典…");
            using (var swap = new SafeFileReplacer.FileSwapSession())
            {
                foreach (var file in remote.Files)
                    swap.StageCopy(Path.Combine(staging, file.Name), Path.Combine(cnDir, file.Name));
                swap.Apply(beforeMoveTarget);
                swap.Commit();
            }

            if (deployAfter && !WanxiangDictService.IsActive(targetRime))
            {
                progress?.Report("正在重新部署…");
                await RimeProcessService.DeployOrThrowAsync();
            }
        }
        finally
        {
            try { Directory.Delete(staging, recursive: true); } catch { }
        }
    }

    private static async Task DownloadAsync(
        HttpClient http,
        string commit,
        RemoteFile file,
        string dest,
        int readStallTimeoutMs,
        CancellationToken ct)
    {
        Exception? first = null;
        foreach (var url in new[]
                 {
                     $"https://raw.githubusercontent.com/{Repo}/{commit}/cn_dicts/{file.Name}",
                     $"https://cdn.jsdelivr.net/gh/{Repo}@{commit}/cn_dicts/{file.Name}",
                     $"https://cnb.cool/{Repo}/-/git/raw/{commit}/cn_dicts/{file.Name}"
                 })
        {
            try
            {
                await SafeFileReplacer.DownloadToFileWithStallTimeoutAsync(http, url, dest, readStallTimeoutMs, null, ct);
                if (await MatchesAsync(dest, file, ct)) return;
                SafeFileReplacer.TryDeleteFile(dest);
                throw new InvalidDataException($"{file.Name} 下载的内容不完整，已停止更新，原来的词库没有动。");
            }
            catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
            catch (Exception ex) { first ??= ex; }
        }
        throw first!;
    }
}
