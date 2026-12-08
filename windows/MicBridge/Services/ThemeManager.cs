using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Linq;
using System.Windows;
using System.Windows.Media;

namespace MicBridge.Services;

/// <summary>One theme: its id (shared with the phone), file in Themes/, name and colours for the picker.</summary>
public sealed record ThemeInfo(string Id, string File, string Name, string Tag, string Bg, string Text, string Accent, string Live, bool Square)
{
    /// <summary>Background of the little preview in the theme picker.</summary>
    public Brush PreviewBrush => Id switch
    {
        "glass" => Gradient(true, "#2B5CFF", "#8E44EC", "#FF6A3D"),
        "navy" => Gradient(false, "#2A475E", "#1B2838"),
        "aero" => Gradient(false, "#B2CDE8", "#FFFFFF"),
        "amber" => new RadialGradientBrush((Color)ColorConverter.ConvertFromString("#2B1B05"), Colors.Black)
        {
            Center = new Point(0, 0),
            GradientOrigin = new Point(0, 0),
            RadiusX = 1.2,
            RadiusY = 1.2,
        },
        "pixel" => Gradient(false, "#5E9BE6", "#5DA130", "#6B4A2E"),
        _ => Solid(Bg),
    };

    public Brush TextBrush => Solid(Text);
    public Brush AccentBrush => Solid(Accent);
    public Brush LiveBrush => Solid(Live);
    public CornerRadius DotRadius => new(Square ? 0 : 11);

    private static SolidColorBrush Solid(string hex)
    {
        var b = new SolidColorBrush((Color)ColorConverter.ConvertFromString(hex));
        b.Freeze();
        return b;
    }

    private static LinearGradientBrush Gradient(bool diagonal, params string[] colors)
    {
        var b = new LinearGradientBrush
        {
            StartPoint = new Point(0, 0),
            EndPoint = diagonal ? new Point(1, 1) : new Point(0, 1),
        };
        for (int i = 0; i < colors.Length; i++)
            b.GradientStops.Add(new GradientStop((Color)ColorConverter.ConvertFromString(colors[i]), colors.Length == 1 ? 0 : (double)i / (colors.Length - 1)));
        b.Freeze();
        return b;
    }
}

/// <summary>Swaps the theme dictionary (Themes/&lt;File&gt;.xaml) at runtime.</summary>
public static class ThemeManager
{
    public const string Default = "dark";

    /// <summary>All themes in the order the picker shows them. Ids match the phone (AppTheme.id).</summary>
    public static readonly IReadOnlyList<ThemeInfo> All = new[]
    {
        new ThemeInfo("dark", "Dark", Tr.K("Темна"), Tr.K("класика"), "#0E1014", "#F2F4F8", "#8B7CFF", "#3DDC97", false),
        new ThemeInfo("light", "Light", Tr.K("Світла"), Tr.K("класика"), "#F0F2F6", "#151821", "#5B4BD6", "#087A50", false),
        new ThemeInfo("xmas", "Christmas", Tr.K("Різдвяна"), Tr.K("святкова"), "#0F1522", "#EEF1F6", "#D7B56D", "#6DB58C", false),
        new ThemeInfo("summer", "Summer", Tr.K("Літо"), Tr.K("сонце й море"), "#FFF7EA", "#2B2118", "#0A7C86", "#1F8A4C", false),
        new ThemeInfo("indigo", "Indigo", Tr.K("Індиго"), Tr.K("нічний чат"), "#2B2D33", "#F2F3F5", "#5160E6", "#2BAA60", false),
        new ThemeInfo("glass", "Glass", Tr.K("Прозора"), Tr.K("скло й рух"), "#05070D", "#FFFFFF", "#0A84FF", "#30D158", false),
        new ThemeInfo("aero", "Aero", Tr.K("Семірка"), Tr.K("блакитне скло"), "#F3F6FA", "#1E1E1E", "#2B79C2", "#06B025", false),
        new ThemeInfo("amber", "Amber", Tr.K("Бурштин"), Tr.K("ретро-меню"), "#000000", "#F4D7A4", "#FFA000", "#FFA000", true),
        new ThemeInfo("olive", "Olive", Tr.K("Олива"), Tr.K("класичний лаунчер"), "#4C5844", "#D8DED3", "#C4B550", "#A6C46A", true),
        new ThemeInfo("navy", "Navy", Tr.K("Сапфір"), Tr.K("сучасний лаунчер"), "#1B2838", "#C7D5E0", "#66C0F4", "#5BA32B", true),
        new ThemeInfo("pixel", "Pixel", Tr.K("Кубічна"), Tr.K("блоковий лаунчер"), "#262626", "#FFFFFF", "#3C8527", "#52A535", true),
    };

    /// <summary>
    /// A known theme id. Settings from 1.x stored "Dark", "Light" or "Christmas"; those map to the new ids.
    /// </summary>
    public static string Normalize(string? id)
    {
        if (string.IsNullOrWhiteSpace(id)) return Default;
        string lower = id.Trim().ToLowerInvariant();
        if (lower == "christmas") lower = "xmas";
        return All.Any(t => t.Id == lower) ? lower : Default;
    }

    public static ThemeInfo Get(string? id)
    {
        string n = Normalize(id);
        return All.First(t => t.Id == n);
    }

    /// <summary>The theme shown now (its id).</summary>
    public static string CurrentId { get; private set; } = Default;

    /// <summary>After a theme is applied.</summary>
    public static event Action? Changed;

    public static void Apply(string? id)
    {
        ThemeInfo theme = Get(id);
        CurrentId = theme.Id;
        var dictionary = new ResourceDictionary
        {
            Source = new Uri($"pack://application:,,,/Themes/{theme.File}.xaml", UriKind.Absolute),
        };
        // App.xaml keeps the theme as the first merged dictionary.
        Collection<ResourceDictionary> merged = Application.Current.Resources.MergedDictionaries;
        if (merged.Count > 0) merged[0] = dictionary;
        else merged.Add(dictionary);
        Changed?.Invoke();
    }
}
