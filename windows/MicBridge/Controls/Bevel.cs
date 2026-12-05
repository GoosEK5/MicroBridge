using System.Windows;
using System.Windows.Media;

namespace MicBridge;

/// <summary>
/// Edge colours for buttons: the light top-left and dark bottom-right edge of the classic theme,
/// the shine and lip of the blocky launcher, the inner white line of Windows 7. Set by the theme styles.
/// </summary>
public static class Bevel
{
    public static readonly DependencyProperty TopLeftProperty = DependencyProperty.RegisterAttached(
        "TopLeft", typeof(Brush), typeof(Bevel), new FrameworkPropertyMetadata(Brushes.Transparent));

    public static readonly DependencyProperty BottomRightProperty = DependencyProperty.RegisterAttached(
        "BottomRight", typeof(Brush), typeof(Bevel), new FrameworkPropertyMetadata(Brushes.Transparent));

    public static Brush GetTopLeft(DependencyObject o) => (Brush)o.GetValue(TopLeftProperty);
    public static void SetTopLeft(DependencyObject o, Brush value) => o.SetValue(TopLeftProperty, value);
    public static Brush GetBottomRight(DependencyObject o) => (Brush)o.GetValue(BottomRightProperty);
    public static void SetBottomRight(DependencyObject o, Brush value) => o.SetValue(BottomRightProperty, value);
}
