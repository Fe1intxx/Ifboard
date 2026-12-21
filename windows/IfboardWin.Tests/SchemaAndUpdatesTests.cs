using System.IO;
using System.IO.Compression;
using System.Net;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text;
using IfboardWin.Models;
using IfboardWin.Services;
using Xunit;

namespace IfboardWin.Tests;

public class SchemaAndUpdatesTests
{
    private sealed class MapHttpHandler(Func<HttpRequestMessage, HttpResponseMessage> handle) : HttpMessageHandler
    {
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken cancellationToken) =>
            Task.FromResult(handle(request));
    }

    [Fact]
    public void CatalogFiltersOutTouchOnlySchemasAndCategorizesCorrectly()
    {
        const string json = """
        {
          "schemas": [
            { "id": "t9_pinyin", "name": "九键拼音", "category": "full_pinyin", "note": "九宫格", "license": "MIT", "files": [] },
            { "id": "shuangpin_14key", "name": "14 键双拼", "category": "double_pinyin", "note": "触屏", "license": "MIT", "files": [] },
            { "id": "mobile_only", "name": "手机方案", "category": "shape", "platforms": ["android", "ios"], "files": [] },
            { "id": "wubi86_jidian", "name": "五笔 86", "category": "shape", "note": "极点五笔", "license": "GPL", "files": [] },
            { "id": "jyut6ping3", "name": "粤拼", "category": "bopomofo_dialect", "note": "粤语拼音", "license": "CC-BY", "files": [] }
          ]
        }
        """;

        var parsed = SchemaCatalogService.ParseCatalogJson(json);
        Assert.Equal(2, parsed.Count);
        Assert.Contains(parsed, x => x.Id == "wubi86_jidian");
        Assert.Contains(parsed, x => x.Id == "jyut6ping3");
        Assert.DoesNotContain(parsed, x => x.Id is "t9_pinyin" or "shuangpin_14key" or "mobile_only");

        var tmp = Path.Combine(Path.GetTempPath(), $"ifb-cat-{Guid.NewGuid():N}");
        Directory.CreateDirectory(tmp);
        try
        {
            File.WriteAllText(Path.Combine(tmp, "my_custom.schema.yaml"), "schema:\n  name: 我的自定义\n");
            var groups = SchemaCatalogService.BuildCategorizedSchemas("rime_ice", wanxiangActive: false, rimeDir: tmp, dataDir: tmp, catalogOverride: parsed);
            Assert.Contains(groups[SchemaCategory.ShapeCode], s => s.Id == "wubi86_jidian");
            Assert.Contains(groups[SchemaCategory.BopomofoDialect], s => s.Id == "jyut6ping3");
            Assert.Contains(groups[SchemaCategory.CustomImported], s => s.Id == "my_custom" && s.Name == "我的自定义");
        }
        finally
        {
            try { Directory.Delete(tmp, recursive: true); } catch { }
        }
    }

    [Fact]
    public async Task SchemaDownloadVerifiesSha256UsesMirrorAndRollsBackOnFailure()
    {
        var tmp = Path.Combine(Path.GetTempPath(), $"ifb-schdl-{Guid.NewGuid():N}");
        var rimeDir = Path.Combine(tmp, "rime");
        var dataDir = Path.Combine(tmp, "data");
        Directory.CreateDirectory(rimeDir);
        Directory.CreateDirectory(dataDir);

        try
        {
            var goodBytes = "schema:\n  schema_id: demo\n  name: Demo\n"u8.ToArray();
            var goodSha = Convert.ToHexString(SHA256.HashData(goodBytes)).ToLowerInvariant();
            var oldTarget = Path.Combine(rimeDir, "demo.schema.yaml");
            File.WriteAllText(oldTarget, "OLD_CONTENT");

            // 主地址 500，镜像成功 → 校验通过
            var okEntry = new SchemaCatalogService.CatalogSchemaEntry
            {
                Id = "demo",
                Name = "Demo",
                Category = "shape",
                Files =
                [
                    new() { Url = "https://primary.test/demo.yaml", Mirror = "https://mirror.test/demo.yaml", Path = "demo.schema.yaml", Sha256 = goodSha, Size = goodBytes.Length }
                ]
            };

            using (var http = new HttpClient(new MapHttpHandler(req =>
                req.RequestUri!.Host == "primary.test"
                    ? new HttpResponseMessage(HttpStatusCode.InternalServerError)
                    : new HttpResponseMessage(HttpStatusCode.OK) { Content = new ByteArrayContent(goodBytes) })))
            {
                var rec = await SchemaCatalogService.DownloadAndInstallAsync(okEntry, rimeDir, dataDir, http);
                Assert.Equal(goodSha, rec.FileSha256["demo.schema.yaml"]);
                Assert.Equal(Encoding.UTF8.GetString(goodBytes), File.ReadAllText(oldTarget));
            }

            // 摘要不符时抛出并保留原文件内容不变
            var badEntry = new SchemaCatalogService.CatalogSchemaEntry
            {
                Id = "demo",
                Name = "Demo",
                Category = "shape",
                Files =
                [
                    new() { Url = "https://mirror.test/demo.yaml", Path = "demo.schema.yaml", Sha256 = new string('0', 64), Size = goodBytes.Length }
                ]
            };
            using (var http = new HttpClient(new MapHttpHandler(_ =>
                new HttpResponseMessage(HttpStatusCode.OK) { Content = new ByteArrayContent("CORRUPTED"u8.ToArray()) })))
            {
                await Assert.ThrowsAsync<InvalidDataException>(() =>
                    SchemaCatalogService.DownloadAndInstallAsync(badEntry, rimeDir, dataDir, http));
                Assert.Equal(Encoding.UTF8.GetString(goodBytes), File.ReadAllText(oldTarget));
            }

            // 清单 SHA-256 变化能被 FindUpdatableSchemas 检出
            var updatable = SchemaCatalogService.FindUpdatableSchemas(dataDir, [badEntry]);
            Assert.Single(updatable);
            Assert.Equal("demo", updatable[0].Entry.Id);
        }
        finally
        {
            try { Directory.Delete(tmp, recursive: true); } catch { }
        }
    }

    [Fact]
    public async Task RimeIceUpdaterOnlyFetchesChangedDictsAndRollsBack()
    {
        var tmp = Path.Combine(Path.GetTempPath(), $"ifb-ice-{Guid.NewGuid():N}");
        var rimeDir = Path.Combine(tmp, "rime");
        var cn = Path.Combine(rimeDir, "cn_dicts");
        Directory.CreateDirectory(cn);

        static string Sha(string s)
        {
            var b = Encoding.UTF8.GetBytes(s);
            return Convert.ToHexString(SHA1.HashData([.. Encoding.ASCII.GetBytes($"blob {b.Length}\0"), .. b])).ToLowerInvariant();
        }

        try
        {
            File.WriteAllText(Path.Combine(cn, "base.dict.yaml"), "OLD_BASE");
            File.WriteAllText(Path.Combine(cn, "ext.dict.yaml"), "SAME");
            File.WriteAllText(Path.Combine(rimeDir, "default.custom.yaml"), "KEEP_MY_SETTINGS");
            var served = "CORRUPTED";
            using var http = new HttpClient(new MapHttpHandler(req =>
            {
                var url = req.RequestUri!.ToString();
                var body = url == RimeIceDictUpdater.CommitApi
                    ? """[{"sha":"abcdef1234","commit":{"committer":{"date":"2026-12-14T05:27:59Z"}}}]"""
                    : url.StartsWith(RimeIceDictUpdater.TreeApi)
                        ? $$"""{"tree":[{"path":"cn_dicts/base.dict.yaml","size":11,"sha":"{{Sha("NEW_BASE_V2")}}"},{"path":"cn_dicts/ext.dict.yaml","size":4,"sha":"{{Sha("SAME")}}"},{"path":"README.md","size":1,"sha":"x"}]}"""
                        : served;
                return new HttpResponseMessage(HttpStatusCode.OK) { Content = new StringContent(body) };
            }));

            var remote = await RimeIceDictUpdater.CheckUpdateAsync(http, rimeDir: rimeDir);
            Assert.Equal("2026-12-14", remote.TagName);
            Assert.Equal("base.dict.yaml", Assert.Single(remote.Files).Name); // 没变的不用下

            // 内容对不上：报错，原来的一个字都不动
            await Assert.ThrowsAsync<InvalidDataException>(() =>
                RimeIceDictUpdater.UpdateFromReleaseAsync(remote, null, http, rimeDir, deployAfter: false));
            Assert.Equal("OLD_BASE", File.ReadAllText(Path.Combine(cn, "base.dict.yaml")));

            served = "NEW_BASE_V2";
            await RimeIceDictUpdater.UpdateFromReleaseAsync(remote, null, http, rimeDir, deployAfter: false);
            Assert.Equal("NEW_BASE_V2", File.ReadAllText(Path.Combine(cn, "base.dict.yaml")));
            Assert.Equal("KEEP_MY_SETTINGS", File.ReadAllText(Path.Combine(rimeDir, "default.custom.yaml")));
            Assert.False(RimeIceDictUpdater.HasUpdateAvailable(await RimeIceDictUpdater.CheckUpdateAsync(http, rimeDir: rimeDir)));
        }
        finally
        {
            try { Directory.Delete(tmp, recursive: true); } catch { }
        }
    }

    [Fact]
    public async Task UpdateAllCoordinatorChecksAllSixAndUpdatesAvailableItems()
    {
        var updatedIce = false;
        var hooks = new UpdateAllService.CheckHooks
        {
            CheckApp = _ => Task.FromResult((true, "已是最新", (string?)null)),
            CheckRimeIce = _ => Task.FromResult(new RimeIceDictUpdater.RemoteRelease("2026-12-20", "", [])),
            HasRimeIceUpdate = _ => true,
            UpdateRimeIce = (_, _, _) => { updatedIce = true; return Task.CompletedTask; },
            IsWanxiangInstalled = () => false,
            IsWanxiangActive = () => false,
            IsGrammarInstalled = () => false,
            CountInstalledCatalogSchemas = () => 0,
            CanSync = () => true,
            NeedsRestoreChoice = () => false,
            RunSync = (_, _) => Task.FromResult(new SyncResult(1, 0, [], Via: "Cloudflare"))
        };

        var items = await UpdateAllService.RunAllChecksAsync(hooks: hooks);
        Assert.Equal(6, items.Count);
        Assert.Equal(UpdateAllService.ItemState.UpToDate, items[0].State);
        Assert.Equal(UpdateAllService.ItemState.UpdateAvailable, items[1].State);
        Assert.Equal(UpdateAllService.ItemState.NotInstalled, items[2].State);
        Assert.Equal(UpdateAllService.ItemState.NotInstalled, items[3].State);
        Assert.Equal(UpdateAllService.ItemState.NotInstalled, items[4].State);
        Assert.Equal(UpdateAllService.ItemState.Synced, items[5].State);

        var deploys = 0;
        var (ok, fail) = await UpdateAllService.UpdateAllAvailableAsync(items, deploy: () => { deploys++; return Task.CompletedTask; });
        Assert.Equal(1, deploys);
        Assert.Equal(1, ok);
        Assert.Equal(0, fail);
        Assert.True(updatedIce);
        Assert.Equal(UpdateAllService.ItemState.UpToDate, items[1].State);
    }

    [Fact]
    public async Task UpdateAllOnlyAsksAboutTheDictionaryInUse()
    {
        var iceChecked = false;
        var wxChecked = false;
        UpdateAllService.CheckHooks Hooks(bool wanxiangActive) => new()
        {
            CheckApp = _ => Task.FromResult((true, "已是最新", (string?)null)),
            CheckRimeIce = _ => { iceChecked = true; return Task.FromResult(new RimeIceDictUpdater.RemoteRelease("2026-12-20", "", [])); },
            HasRimeIceUpdate = _ => true,
            IsWanxiangInstalled = () => true,
            IsWanxiangActive = () => wanxiangActive,
            CheckWanxiang = _ => { wxChecked = true; throw new IOException("不该查万象"); },
            IsGrammarInstalled = () => false,
            CountInstalledCatalogSchemas = () => 0,
            CanSync = () => false,
            NeedsRestoreChoice = () => false
        };

        var usingWanxiang = await UpdateAllService.RunAllChecksAsync(hooks: Hooks(true));
        Assert.False(iceChecked);
        Assert.Equal(UpdateAllService.ItemState.Skipped, usingWanxiang[1].State);

        wxChecked = false;
        var usingIce = await UpdateAllService.RunAllChecksAsync(hooks: Hooks(false));
        Assert.True(iceChecked);
        Assert.False(wxChecked);
        Assert.Equal(UpdateAllService.ItemState.UpdateAvailable, usingIce[1].State);
        Assert.Equal(UpdateAllService.ItemState.Skipped, usingIce[2].State);
    }

    [Fact]
    public async Task UpdateAllDeploysOnceAndOneFailureDoesNotStopTheRest()
    {
        UpdateAllService.CheckItem Item(string key, Func<Task> run) => new()
        {
            Key = key, Title = key, State = UpdateAllService.ItemState.UpdateAvailable, UpdateAsync = (_, _) => run()
        };
        var items = new List<UpdateAllService.CheckItem>
        {
            Item("a", () => Task.CompletedTask),
            Item("b", () => throw new IOException("断网")),
            Item("c", () => Task.CompletedTask)
        };
        var deploys = 0;
        var (ok, fail) = await UpdateAllService.UpdateAllAvailableAsync(items, deploy: () => { deploys++; return Task.CompletedTask; });
        Assert.Equal((2, 1, 1), (ok, fail, deploys));
        Assert.Equal(UpdateAllService.ItemState.Failed, items[1].State);
        Assert.Equal("已更新完成", items[2].Detail);
    }
}
