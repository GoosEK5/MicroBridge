using System.Globalization;
using System.Windows;
using System.Windows.Controls;

namespace MicBridge;

/// <summary>
/// Text that some themes show in capitals (the retro menu, the modern launcher), WPF having no
/// text-transform. Set <see cref="Caption"/> and bind <see cref="Upper"/> to a theme value.
/// </summary>
public sealed class CapsText : TextBlock
{
    public static readonly DependencyProperty CaptionProperty = DependencyProperty.Register(
        nameof(Caption), typeof(string), typeof(CapsText), new PropertyMetadata("", Changed));

    public static readonly DependencyProperty UpperProperty = DependencyProperty.Register(
        nameof(Upper), typeof(bool), typeof(CapsText), new PropertyMetadata(false, Changed));

    public string Caption
    {
        get => (string)GetValue(CaptionProperty);
        set => SetValue(CaptionProperty, value);
    }

    public bool Upper
    {
        get => (bool)GetValue(UpperProperty);
        set => SetValue(UpperProperty, value);
    }

    private static void Changed(DependencyObject d, DependencyPropertyChangedEventArgs e)
    {
        var t = (CapsText)d;
        string caption = t.Caption ?? "";
        t.Text = t.Upper ? caption.ToUpper(CultureInfo.CurrentCulture) : caption;
    }
}
