using System;
using System.Collections.ObjectModel;
using System.Windows;

namespace MicBridge.Services;

/// <summary>Swaps the colour dictionary (Themes/Dark.xaml, Light.xaml, Christmas.xaml) at runtime.</summary>
public static class ThemeManager
{
    public const string Dark = "Dark";
    public const string Light = "Light";
    public const string Christmas = "Christmas";

    public static string Normalize(string? name) =>
        name is Light or Christmas ? name : Dark;

    public static void Apply(string? name)
    {
        string theme = Normalize(name);
        var dictionary = new ResourceDictionary
        {
            Source = new Uri($"pack://application:,,,/Themes/{theme}.xaml", UriKind.Absolute),
        };
        // App.xaml keeps the colour theme as the first merged dictionary.
        Collection<ResourceDictionary> merged = Application.Current.Resources.MergedDictionaries;
        if (merged.Count > 0) merged[0] = dictionary;
        else merged.Add(dictionary);
    }
}
