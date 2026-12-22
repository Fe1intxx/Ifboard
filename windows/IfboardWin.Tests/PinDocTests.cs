using IfboardWin.Services;
using Xunit;

namespace IfboardWin.Tests;

public class PinDocTests
{
    /// <summary>和安卓、iOS 测试里的向量一样</summary>
    [Fact]
    public void SameFormatOnEveryPlatform()
    {
        Assert.Equal("670d9743542cae3ea7ebe36af56bd536", PinDoc.Key("你好"));
        var doc = new PinDoc(new Dictionary<string, PinDoc.Record>
        {
            [PinDoc.Key("你好")] = new("你好", true, false, 1000),
            [PinDoc.Key("abc")] = new(null, false, true, 2000)
        });
        Assert.Equal("f30b90f743c7ea3b", doc.Digest);
        Assert.Equal(doc.Digest, PinDoc.Decode(doc.Encode())!.Digest);
    }

    [Fact]
    public void NewerChangeWinsBothWays()
    {
        var a = new PinDoc().Pin("x", 100);
        var b = a.Unpin("x", true, 150);
        Assert.Empty(PinDoc.Merge(a, b, 200).Live);
        Assert.Empty(PinDoc.Merge(b, a, 200).Live);
        Assert.Equal("x", Assert.Single(PinDoc.Merge(b, b.Pin("x", 10), 200).Live).Text);
        Assert.Empty(PinDoc.Merge(b, new PinDoc(), 150 + PinDoc.TombstoneMs).Items);
    }

    [Fact]
    public void BadDataIsRefused()
    {
        Assert.Null(PinDoc.Decode("oops"u8.ToArray()));
        Assert.Empty(PinDoc.Decode("""{"v":1,"items":{"k":{"p":true,"ts":1}}}"""u8.ToArray())!.Items);
    }
}
