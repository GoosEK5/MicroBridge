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

public sealed record FaqItem(string Question, string[] Steps)
{
    public string StepsText => string.Join("\n", System.Linq.Enumerable.Select(Steps, (s, i) => $"{i + 1}.  {s}"));
}
