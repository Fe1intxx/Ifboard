using System.IO;
using System.Text;
using System.Text.RegularExpressions;

namespace IfboardWin.Services;

/// <summary>
/// 管理自动学到的英文/字母数字词：从 Rime 同步快照（sync/*/ifb_learn.userdb.txt）读取词条与次数，
/// 同一个词的多种大小写按 PreferredForm 选择（与安卓 WordLearner.preferredForm 一致）；
/// 删除 / 全部清除时写入共享屏蔽表 ifb_learn_block.txt（跨设备同步后不会恢复）。
/// </summary>
public static partial class LearnedWordsService
{
    public const int CaseWeight = 4;

    public sealed record LearnedWordEntry(string Word, int Count);

    [GeneratedRegex(@"c=(-?\d+)", RegexOptions.CultureInvariant)]
    private static partial Regex CountRegex();

    /// <summary>
    /// 同一个词的几种大小写里该显示哪一种（与安卓 WordLearner.preferredForm 一致）：
    /// 大写写法的最大次数 × 4 ≥ 小写写法次数时用大写，否则用小写。
    /// 例如 Ifboard 2 次、ifboard 7 次 → 2×4 = 8 ≥ 7 → 返回 "Ifboard"。
    /// </summary>
    public static string PreferredForm(IReadOnlyDictionary<string, int> forms)
    {
        if (forms == null || forms.Count == 0)
            throw new ArgumentException("forms 不能为空", nameof(forms));

        string? bestUpper = null;
        var bestUpperCount = int.MinValue;
        string? bestLower = null;
        var bestLowerCount = int.MinValue;

        foreach (var (form, count) in forms)
        {
            if (form.Any(char.IsUpper))
            {
                if (bestUpper == null || count > bestUpperCount)
                {
                    bestUpper = form;
                    bestUpperCount = count;
                }
            }
            else
            {
                if (bestLower == null || count > bestLowerCount)
                {
                    bestLower = form;
                    bestLowerCount = count;
                }
            }
        }

        if (bestUpper == null) return bestLower!;
        if (bestLower == null) return bestUpper;
        return (long)bestUpperCount * CaseWeight >= bestLowerCount ? bestUpper : bestLower;
    }

    public static HashSet<string> ParseBlocked(string? text)
    {
        var set = new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        if (string.IsNullOrEmpty(text)) return set;
        foreach (var raw in text.Split('\n'))
        {
            var s = raw.Trim();
            if (s.Length == 0 || s.StartsWith('#')) continue;
            set.Add(s.ToLowerInvariant());
        }
        return set;
    }

    public static HashSet<string> ReadBlocked(string rimeUserDir)
    {
        var path = Path.Combine(rimeUserDir, LearnLua.BlockFile);
        if (!File.Exists(path)) return new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        try
        {
            return ParseBlocked(File.ReadAllText(path, Encoding.UTF8));
        }
        catch
        {
            return new HashSet<string>(StringComparer.OrdinalIgnoreCase);
        }
    }

    public static void WriteBlocked(string rimeUserDir, IEnumerable<string> words)
    {
        Directory.CreateDirectory(rimeUserDir);
        var sorted = words
            .Select(w => w.Trim().ToLowerInvariant())
            .Where(w => w.Length > 0)
            .Distinct(StringComparer.Ordinal)
            .OrderBy(w => w, StringComparer.Ordinal)
            .ToList();

        var sb = new StringBuilder(LearnLua.BlockHeader);
        foreach (var w in sorted)
        {
            sb.Append(w).Append('\n');
        }
        // 这里只在用户改动时写：恢复了最后一个词也要让别的设备知道
        if (sorted.Count == 0) sb.Append(LearnLua.ClearedMark).Append('\n');

        var path = Path.Combine(rimeUserDir, LearnLua.BlockFile);
        SettingsSyncEngine.WriteAtomically(path, new UTF8Encoding(false).GetBytes(sb.ToString()), 0L);
    }

    /// <summary>
    /// 解析 Rime 同步目录中各设备快照（*/ifb_learn.userdb.txt）里未被屏蔽的英文学词条目（按使用次数降序）。
    /// 同一种大小写跨设备取最大值（避免合并后的快照重复相加），不同大小写计数合并并按 PreferredForm 选显示写法。
    /// </summary>
    public static IReadOnlyList<LearnedWordEntry> ListLearned(string rimeUserDir, string? syncRoot = null)
    {
        var blocked = ReadBlocked(rimeUserDir);
        var syncDir = string.IsNullOrWhiteSpace(syncRoot) ? Path.Combine(rimeUserDir, "sync") : syncRoot;
        if (!Directory.Exists(syncDir)) return [];

        var grouped = new Dictionary<string, Dictionary<string, int>>(StringComparer.OrdinalIgnoreCase);
        foreach (var devDir in Directory.EnumerateDirectories(syncDir))
        {
            var file = Path.Combine(devDir, "ifb_learn.userdb.txt");
            if (!File.Exists(file)) continue;
            try
            {
                foreach (var line in File.ReadLines(file, Encoding.UTF8))
                {
                    if (line.Length == 0 || line[0] == '#') continue;
                    var parts = line.Split('\t');
                    if (parts.Length < 3) continue;
                    var word = parts[1].Trim();
                    if (word.Length == 0) continue;
                    var m = CountRegex().Match(parts[2]);
                    if (!m.Success || !int.TryParse(m.Groups[1].Value, out var count) || count <= 0) continue;
                    var key = word.ToLowerInvariant();
                    if (blocked.Contains(key)) continue;

                    if (!grouped.TryGetValue(key, out var forms))
                    {
                        forms = new Dictionary<string, int>(StringComparer.Ordinal);
                        grouped[key] = forms;
                    }
                    if (!forms.TryGetValue(word, out var prev) || count > prev)
                        forms[word] = count;
                }
            }
            catch
            {
                // 单个快照文件可读失败时跳过，不影响其他设备快照
            }
        }

        return grouped.Values
            .Select(forms => new LearnedWordEntry(PreferredForm(forms), forms.Values.Sum()))
            .OrderByDescending(x => x.Count)
            .ThenBy(x => x.Word, StringComparer.OrdinalIgnoreCase)
            .ToList();
    }

    public static int BlockWords(string rimeUserDir, IEnumerable<string> words)
    {
        var toAdd = words
            .Select(w => w.Trim().ToLowerInvariant())
            .Where(w => w.Length > 0)
            .Distinct(StringComparer.Ordinal)
            .ToList();
        if (toAdd.Count == 0) return 0;

        var existing = ReadBlocked(rimeUserDir);
        var added = 0;
        foreach (var w in toAdd)
        {
            if (existing.Add(w)) added++;
        }
        WriteBlocked(rimeUserDir, existing);
        return added;
    }

    /// <summary>把词从屏蔽表里拿出来，以后照常出现和学习；返回是否真的有这个词</summary>
    public static bool UnblockWord(string rimeUserDir, string word)
    {
        var existing = ReadBlocked(rimeUserDir);
        if (!existing.Remove(word.Trim().ToLowerInvariant())) return false;
        WriteBlocked(rimeUserDir, existing);
        return true;
    }

    public static int ClearAllLearned(string rimeUserDir, string? syncRoot = null)
    {
        var all = ListLearned(rimeUserDir, syncRoot);
        if (all.Count == 0) return 0;
        BlockWords(rimeUserDir, all.Select(e => e.Word));
        return all.Count;
    }
}
