using System.Runtime.InteropServices;
using IfboardWin.Services;
using Xunit;

namespace IfboardWin.Tests;

public class ElevationTests
{
    [DllImport("shell32.dll", CharSet = CharSet.Unicode)]
    private static extern IntPtr CommandLineToArgvW(string line, out int count);

    [Fact]
    public void CommandLine_RoundTrips()
    {
        string[] args = ["--send", @"D:\我的 文件\a b.txt", @"C:\目录\", "say \"hi\"", @"x\\""y", Elevation.RelaunchedFlag];
        var p = CommandLineToArgvW(Elevation.BuildCommandLine(@"C:\Program Files\Ifboard\IfboardWin.exe", args), out var n);
        var got = Enumerable.Range(0, n).Select(i => Marshal.PtrToStringUni(Marshal.ReadIntPtr(p, i * IntPtr.Size))!).ToArray();
        Assert.Equal(args, got.Skip(1));
        Assert.Equal(args.SkipLast(1), Elevation.StripFlag(args));
    }

    [Fact]
    public void NeverRelaunchesTwice() => Assert.False(Elevation.RelaunchAsNormalUser([Elevation.RelaunchedFlag]));
}
