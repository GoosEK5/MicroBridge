using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Globalization;
using System.IO;
using System.Linq;
using System.Text.Json;
using System.Windows;
using System.Windows.Data;
using System.Windows.Markup;

namespace MicBridge;

/// <summary>
/// The app's language (3.0). Like gettext, the Ukrainian text in the code is the key: Tr.T("Текст") in C#,
/// {local:Loc 'Текст'} in XAML. i18n/strings.json (shared with the phone, embedded here) holds the English,
/// Spanish and Chinese for each; tools/i18n.py checks in CI that none is missing.
/// </summary>
public sealed class Translator : INotifyPropertyChanged
{
    public const string System = "system";

    /// <summary>The languages, each in its own name, in the order of the picker.</summary>
    public static readonly (string Tag, string Name)[] All =
    {
        ("uk", "Українська"), ("en", "English"), ("es", "Español"), ("zh", "中文"),
    };

    public static Translator Instance { get; } = new();

    private readonly Dictionary<string, Dictionary<string, string>> _table = Load();

    /// <summary>The language shown now: uk, en, es or zh.</summary>
    public string Current { get; private set; } = "uk";

    /// <summary>Goes up on every change; the XAML texts are bound to it.</summary>
    public int Version { get; private set; }

    public event PropertyChangedEventHandler? PropertyChanged;

    /// <summary>After the texts changed: the view model rebuilds its lists and status lines.</summary>
    public event Action? Changed;

    public void Apply(string? choice)
    {
        string lang = Resolve(choice);
        if (lang == Current && Version > 0) return;
        Current = lang;
        Version++;
        // numbers and dates follow the language too
        try
        {
            var culture = CultureInfo.GetCultureInfo(lang == "zh" ? "zh-CN" : lang);
            CultureInfo.CurrentUICulture = culture;
            CultureInfo.DefaultThreadCurrentUICulture = culture;
        }
        catch (CultureNotFoundException)
        {
        }
        PropertyChanged?.Invoke(this, new PropertyChangedEventArgs(nameof(Version)));
        Changed?.Invoke();
    }

    public static string Resolve(string? choice) =>
        All.Any(l => l.Tag == choice) ? choice! : SystemLanguage();

    /// <summary>The Windows display language if MicBridge speaks it, otherwise English.</summary>
    public static string SystemLanguage()
    {
        string l = CultureInfo.InstalledUICulture.TwoLetterISOLanguageName;
        return All.Any(x => x.Tag == l) ? l : "en";
    }

    /// <summary>"Українська", or "As in Windows (English)".</summary>
    public static string NameOf(string? choice) =>
        All.FirstOrDefault(l => l.Tag == choice).Name ??
        Tr.T("Як у Windows ({0})", All.First(l => l.Tag == SystemLanguage()).Name);

    public string Lookup(string key)
    {
        if (Current == "uk") return key;
        return _table.TryGetValue(key, out var t) && t.TryGetValue(Current, out string? s) && !string.IsNullOrEmpty(s) ? s : key;
    }

    private static Dictionary<string, Dictionary<string, string>> Load()
    {
        try
        {
            using Stream? stream = typeof(Translator).Assembly.GetManifestResourceStream("MicBridge.strings.json");
            if (stream == null) return new();
            return JsonSerializer.Deserialize<Dictionary<string, Dictionary<string, string>>>(stream) ?? new();
        }
        catch (Exception)
        {
            return new();
        }
    }
}

/// <summary>Texts in the current language: Tr.T("Текст {0}", x).</summary>
public static class Tr
{
    public static string T(string uk, params object?[] args)
    {
        string s = Translator.Instance.Lookup(uk);
        return args.Length == 0 ? s : string.Format(CultureInfo.CurrentCulture, s, args);
    }

    /// <summary>Marks a Ukrainian text kept as a key and translated where it is shown.</summary>
    public static string K(string uk) => uk;

    /// <summary>A status text kept as its key: it reads right even after the language changes.</summary>
    public static LocText L(string uk, params object?[] args) => new(uk, args);
}

/// <summary>A text remembered as its Ukrainian key and arguments, shown in the language of the moment.</summary>
public sealed record LocText(string Key, object?[] Args)
{
    public override string ToString() => Tr.T(Key, Args);
}

/// <summary>
/// A text in XAML that follows the language: Text="{local:Loc 'Головна'}". Bound to Translator.Version,
/// so a language change updates every such text without restarting.
/// </summary>
[MarkupExtensionReturnType(typeof(object))]
public sealed class LocExtension : MarkupExtension
{
    private static readonly IValueConverter Translate = new TranslateConverter();

    public LocExtension(string text) => Text = text;

    [ConstructorArgument("text")]
    public string Text { get; set; }

    public override object ProvideValue(IServiceProvider services)
    {
        var binding = new Binding(nameof(Translator.Version))
        {
            Source = Translator.Instance,
            Mode = BindingMode.OneWay,
            Converter = Translate,
            ConverterParameter = Text,
        };
        var target = services.GetService(typeof(IProvideValueTarget)) as IProvideValueTarget;
        if (target?.TargetObject is Setter) return binding;
        if (target?.TargetObject is DependencyObject && target.TargetProperty is DependencyProperty) return binding.ProvideValue(services);
        return Tr.T(Text);
    }

    private sealed class TranslateConverter : IValueConverter
    {
        public object Convert(object value, Type targetType, object parameter, CultureInfo culture) => Tr.T((string)parameter);

        public object ConvertBack(object value, Type targetType, object parameter, CultureInfo culture) => Binding.DoNothing;
    }
}
