using System.Windows.Media;
using MicBridge.Services;

namespace MicBridge.ViewModels;

/// <summary>A section in the side menu (or a tab in the classic theme).</summary>
public sealed record NavItem(string Id, string Label, string Hint, Geometry Icon);

/// <summary>A theme in the picker.</summary>
public sealed class ThemeOption : ObservableObject
{
    public ThemeOption(ThemeInfo info) => Info = info;

    public ThemeInfo Info { get; }
    public string Id => Info.Id;
    public string Name => Tr.T(Info.Name);
    public string Tag => Tr.T(Info.Tag);

    private bool _isSelected;
    public bool IsSelected { get => _isSelected; set => Set(ref _isSelected, value); }
}

/// <summary>One question in Help, with its steps.</summary>
/// <summary>A language in the picker.</summary>
public sealed record LanguageOption(string Tag, string Name)
{
    public override string ToString() => Name; // what the closed picker shows
}

/// <summary>A help question: numbered steps (some with a phone screenshot under them), an optional line before and a small note after.</summary>
public sealed record FaqItem(string Question, string[] Steps, string?[]? Pictures = null, string? Intro = null, string? Note = null, bool Last = false)
{
    // a step's pictures are separated by "|": the same screen on a Motorola and on a POCO, side by side
    public System.Collections.Generic.IEnumerable<FaqLine> Lines => System.Linq.Enumerable.Select(Steps, (s, i) => new FaqLine(
        $"{i + 1}.  {s}",
        Pictures != null && i < Pictures.Length && Pictures[i] is string names
            ? System.Array.ConvertAll(names.Split('|'), n => $"pack://application:,,,/Assets/Help/{n}.png")
            : System.Array.Empty<string>()));
}

/// <summary>One numbered step of a help answer; Pictures are screenshots from real phones (by GoosEK5: a Motorola and a POCO).</summary>
public sealed record FaqLine(string Text, string[] Pictures);
