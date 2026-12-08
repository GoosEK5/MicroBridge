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
    public System.Collections.Generic.IEnumerable<FaqLine> Lines => System.Linq.Enumerable.Select(Steps, (s, i) => new FaqLine(
        $"{i + 1}.  {s}",
        Pictures != null && i < Pictures.Length && Pictures[i] != null ? $"pack://application:,,,/Assets/Help/{Pictures[i]}.png" : null));
}

/// <summary>One numbered step of a help answer; Picture is a screenshot from a real phone (by GoosEK5, Motorola).</summary>
public sealed record FaqLine(string Text, string? Picture);
