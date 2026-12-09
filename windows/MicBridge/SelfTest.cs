using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Text;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Input;
using System.Windows.Media;
using System.Windows.Media.Imaging;
using System.Windows.Threading;
using MicBridge.Services;
using MicBridge.ViewModels;

namespace MicBridge;

/// <summary>
/// "MicBridge.exe --selftest &lt;folder&gt;": the build opens the window off-screen, goes through every theme
/// and page, saves a picture of each and fails on any error. Nothing is sent over the network.
/// </summary>
internal static class SelfTest
{
    private sealed class Collector : TraceListener
    {
        public readonly StringBuilder Text = new();
        public override void Write(string? message) => Text.Append(message);
        public override void WriteLine(string? message) => Text.AppendLine(message);
    }

    public static void Run(string folder)
    {
        int code = 0;
        var log = new StringBuilder();
        var bindings = new Collector();
        Directory.CreateDirectory(folder);
        Application app = Application.Current;
        app.DispatcherUnhandledException += (_, e) =>
        {
            log.AppendLine("UNHANDLED: " + e.Exception);
            code = 1;
            e.Handled = true;
        };
        PresentationTraceSources.Refresh();
        PresentationTraceSources.DataBindingSource.Listeners.Add(bindings);
        PresentationTraceSources.DataBindingSource.Switch.Level = SourceLevels.Error;

        try
        {
            // the backup-frame decoder must match the phone's encoder (ProtocolTest.kt checks the other side)
            if (MicBridge.Net.Protocol.MuLawToLinear(0x80) != 32124 || MicBridge.Net.Protocol.MuLawToLinear(0x00) != -32124 ||
                MicBridge.Net.Protocol.MuLawToLinear(0xFF) != 0 || MicBridge.Net.Protocol.DecodeBackup(new byte[240]).Length != 960)
            {
                log.AppendLine("FAILED: μ-law decoder");
                code = 1;
            }

            // Opus (3.0): packets made by the phone's encoder (Concentus Java, the settings of OpusFrames.kt)
            // must decode here to the same 440 Hz tone; lost frames must be concealed without errors
            if (!OpusCheck(log)) code = 1;
            if (!UsbCheck(log)) code = 1;
            if (!VoiceCheck(log)) code = 1;

            Motion.TestMode = true; // still pictures; the connect shots below freeze each effect a third of the way
            ThemeManager.Apply(ThemeManager.Default);
            var testSettings = new AppSettings { Language = "uk" }; // the pictures are in Ukrainian; other languages below
            Translator.Instance.Apply(testSettings.Language);
            var vm = new MainViewModel(testSettings);
            vm.RefreshAdb(); // Start() isn't run here; without this the USB card's status line stays empty
            vm.PrepareForTest();
            var window = new MainWindow(vm)
            {
                WindowStartupLocation = WindowStartupLocation.Manual,
                Left = 0,
                Top = 0,
                Width = 1100,
                Height = 720,
                ShowActivated = false,
                ShowInTaskbar = false,
            };
            window.Show();

            string[] pages = { "home", "phones", "sound", "conn", "look", "app", "help" };
            foreach (ThemeInfo theme in ThemeManager.All)
            {
                vm.PickThemeCommand.Execute(theme.Id);
                vm.ResetWelcomeForTest();
                vm.Page = "home";
                Snap(window, folder, $"{theme.Id}-0-welcome");
                vm.SkipWelcomeCommand.Execute(null);
                foreach (string page in pages)
                {
                    vm.Page = page;
                    Snap(window, folder, $"{theme.Id}-{Array.IndexOf(pages, page) + 1}-{page}");
                }
                vm.Page = "app";
                vm.OpenUninstallForTest();
                Snap(window, folder, $"{theme.Id}-8-uninstall");
                vm.CloseUninstallForTest();
                vm.AskSyncForTest("summer");
                Snap(window, folder, $"{theme.Id}-9-dialog");
                vm.SyncCancelCommand.Execute(null);

                // the moment a phone connects, in this theme's way (Motion.cs)
                vm.Page = "home";
                Motion.FreezeAt = 0.33;
                vm.ConnectForTest(true);
                Snap(window, folder, $"{theme.Id}-10-connect");
                Motion.FinishFrozen();
                Motion.FreezeAt = null;
                Snap(window, folder, $"{theme.Id}-11-connected"); // after the animation: the README's picture
                vm.ConnectForTest(false);

                if (theme.Id == "indigo")
                {
                    vm.Page = "help";
                    window.UpdateLayout();
                    Expander? last = Descendants<Expander>(window).LastOrDefault();
                    if (last != null)
                    {
                        last.IsExpanded = true;
                        window.UpdateLayout();
                        last.BringIntoView();
                        Snap(window, folder, $"{theme.Id}-13-help-last");
                        last.IsExpanded = false;
                    }
                }
                if (theme.Id == "light" && window.FindName("PageScroll") is ScrollViewer pageScroll)
                {
                    vm.Page = "app";
                    window.UpdateLayout();
                    pageScroll.ScrollToEnd();
                    Snap(window, folder, $"{theme.Id}-13-app-end");
                    pageScroll.ScrollToTop();
                }

                // help with the phone's screenshots: the USB answer opened, on a tall window to show it whole
                if (theme.Id is "dark" or "light" or "xmas")
                {
                    vm.Page = "help";
                    window.UpdateLayout();
                    Expander? usb = Descendants<Expander>(window).FirstOrDefault(e => Equals(e.Header, Tr.T("Як під'єднати по USB-кабелю")));
                    if (usb != null)
                    {
                        usb.IsExpanded = true;
                        window.Height = 1500;
                        Snap(window, folder, $"{theme.Id}-12-help-usb");
                        usb.IsExpanded = false;
                        window.Height = 720;
                    }
                    else
                    {
                        log.AppendLine("help: the USB question was not found");
                        code = 1;
                    }
                }
            }

            // the app in the other languages (3.0): home, look and help; then back to Ukrainian
            vm.PickThemeCommand.Execute("dark");
            foreach (string language in new[] { "en", "es", "zh" })
            {
                vm.LanguageForTest(language);
                foreach (string page in new[] { "home", "look", "help" })
                {
                    vm.Page = page;
                    Snap(window, folder, $"lang-{language}-{page}");
                }
                vm.Page = "home";
                Motion.FreezeAt = 0.33;
                vm.ConnectForTest(true);
                Motion.FinishFrozen();
                Motion.FreezeAt = null;
                Snap(window, folder, $"lang-{language}-connected");
                vm.ConnectForTest(false);
            }
            // every text on every page must be in the language shown: scan the window in English
            if (!UntranslatedCheck(window, vm, log)) code = 1;

            vm.LanguageForTest("uk");
            vm.Page = "home";

            // clicking the menu with the animations on, as a person does (2.5.0 broke this on PC)
            if (!NavCheck(window, vm, folder, log)) code = 1;

            // a narrow window: icons-only menu, one column
            vm.PickThemeCommand.Execute("dark");
            window.Width = 620;
            foreach (string page in new[] { "home", "sound", "look" })
            {
                vm.Page = page;
                Snap(window, folder, $"narrow-{page}");
            }
        }
        catch (Exception ex)
        {
            log.AppendLine("FAILED: " + ex);
            code = 1;
        }

        string bindingText = bindings.Text.ToString();
        // a misspelt property name shows up as a "path error"; other binding noise is WPF's own
        if (bindingText.Contains("path error", StringComparison.OrdinalIgnoreCase)) code = 1;
        if (bindingText.Length > 0)
        {
            log.AppendLine("BINDING MESSAGES:");
            log.Append(bindingText);
        }
        File.WriteAllText(Path.Combine(folder, "selftest.txt"), (code == 0 ? "OK\n" : "FAILED\n") + log);
        Environment.Exit(code);
    }

    /// <summary>A 440 Hz tone, amplitude 8000, encoded on the phone side (Java) in 40 frames of 10 ms.</summary>
    private static readonly string[] PhoneOpus =
    {
        "8Ho03YiRz7vnimNUqBxSe/c74atfHJDiA/TPQmHDCCxj0WHlKL4f4PoKdlRzxSr6Xj7lXTueFrguoctQZmdy88pEOfQHB+Y3Z8tLx7jDFietijTWGrr4lV6aJu815rwywlsp4kqToc6QnoDu6lBF/8JMhg1/NOsdxoM=",
        "8GMStLdLpcPikuoIr1woW6k4NzNr1GkhbR+v5NOj9QYH1HQL5XprunEkW5cLGvoFEJFYBtY0HIlOe5DAzaCs3M57ajSlIw==",
        "8GL7OgUxPTAXjQu06YLgALatIRz2Fxxb7/pKztelZF+2WzwgTYOpVSHOMQ7KFsUlbA2b9Q4I9fYGDMcVdoDA0ehFk9U1",
        "8AhRZtFfGfJoezd2JsCZg+y31Eh6JG4YAU5SUdt+V+VfpnjbDD8tPYARJjv58/EbZL+/dFPZJ61KDW9lBV0txj6Bag==",
        "8BI69M0QwG8YigTugakLQwF54PXXY2T/cpx8ruf1023HhL5BcL7zRMlJW8HGEZhyTXjfohxRkGyH9sjQgGtws5TqdPQPQMs0/OB1kaM=",
        "8BJHFu+Yhx8SeZyDi1QVHupYTar/Nsbh5JGt3dWoGwV4EHwMpQrsgnplDxqd5ZUxpzqJ6D+N/zithFOibBJj63iNJdsRPfGAIa7NkhjFh5Lp",
        "8BKtbVG1gjz/w3fueKjjpylXuxJMq3sFPprroXOiNtA5b2JL/HqBzBkh4gZu8zX6ciTzEwvkVTqG109WBRaCgJ0zXmWIqSfyIRKq/6YOlfs9",
        "8BKmg9LwC+QurctHERwNrNpOKSnEsmxlsftkdRNsn5WfheJEJvbI/GrWaOTyNqypraZXnNZ//l0KNn2qYHSw1ssEHG5ik8wkH9/eNLpm0I4F",
        "8AhRZsvh4YYj7+2D4JcuObVzPLmJ6D0ge5XeyBuyZ05dKMoOIlS5OGiQxR5irCMa9lz4Qvex8VV4sc+mt71aoiOCmNc05eheFwC8mmwafwFj",
        "8BI68s03YPaPZ3ZkXQRxoBYxk/7Dzh4ltOcompJU762OMeEII8pzw+rU3z9Z2DOQu/Fnt1TZthlHF6MEmmRF0Q1sJ35QWuS0K8kbQJgQNZGq",
        "8BJHdOm7FQbQolELD+jkYQaFcHc51PECfR3rV6IXOSfMAkp6bDjHR3b/Gm9Sofr5OxW7eXHbamNXR/ANRm01Y61EQZMRHfGAp/a0Z5GDX5Li",
        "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",
    };

    /// <summary>The ADB-interface signature is recognised and the USB scan runs on this Windows.</summary>
    /// <summary>
    /// "Голос ближче" and the denoise mix: a quiet "voice" comes out louder, a loud one calmer,
    /// never above the limiter's ceiling and never NaN (with RNNoise mixed in, too).
    /// </summary>
    private static bool VoiceCheck(StringBuilder log)
    {
        bool ok = true;
        foreach (bool denoise in new[] { false, true })
        {
            using var dsp = new MicBridge.Audio.Dsp(48000) { VoiceCloser = true, NoiseSuppression = denoise, DenoiseStrength = 0.6f };
            var random = new Random(5);
            double Run(double db, int seconds)
            {
                double sum = 0;
                int n = 0;
                float amp = (float)Math.Pow(10, db / 20) * 1.4f;
                var frame = new float[480];
                for (int f = 0; f < seconds * 100; f++)
                {
                    bool syllable = f / 15 % 2 == 0; // 150 ms on, 150 ms off
                    for (int i = 0; i < frame.Length; i++)
                        frame[i] = syllable ? amp * (float)Math.Sin(2 * Math.PI * 200 * (f * 480 + i) / 48000.0) : 0.0005f * (float)(random.NextDouble() - 0.5);
                    dsp.Process(frame);
                    foreach (float v in frame)
                    {
                        if (float.IsNaN(v) || Math.Abs(v) > 0.9f) ok = false;
                        if (f >= seconds * 50 && syllable) { sum += v * v; n++; }
                    }
                }
                return 10 * Math.Log10(sum / Math.Max(n, 1) + 1e-12);
            }
            double quiet = Run(-40, 8), loud = Run(-10, 8);
            log.AppendLine($"voice (denoise {denoise}): quiet −40 → {quiet:0.0} dB, loud −10 → {loud:0.0} dB");
            // RNNoise may take a steady tone for noise: there only "no NaN, no clipping" counts
            if (!denoise && (quiet < -36 || loud > -9)) ok = false;
        }
        if (!ok) log.AppendLine("FAILED: voice chain");
        return ok;
    }

    private static bool UsbCheck(StringBuilder log)
    {
        int count = UsbDevices.CountDevices();
        bool ok = UsbDevices.IsAdbInterface(@"USB\Class_ff&SubClass_42&Prot_01")
            && UsbDevices.IsAdbInterface(@"USB\CLASS_FF&SUBCLASS_42&PROT_01")
            && !UsbDevices.IsAdbInterface(@"USB\Class_ff&SubClass_42&Prot_03")
            && !UsbDevices.IsAdbInterface(@"USB\Class_08&SubClass_06&Prot_50")
            && count >= 0;
        log.AppendLine($"usb scan: {(ok ? "OK" : "FAILED")} ({count} USB devices, ADB interface: {UsbDevices.AdbInterfacePresent()})");
        return ok;
    }

    private static bool OpusCheck(StringBuilder log)
    {
        try
        {
            var rx = new MicBridge.Net.OpusReceiver();
            double sum = 0;
            int count = 0, crossings = 0;
            short prev = 0;
            for (int f = 0; f < PhoneOpus.Length; f++)
            {
                ReadOnlySpan<byte> pcm = rx.Decode(Convert.FromBase64String(PhoneOpus[f]));
                if (pcm.Length != 960)
                {
                    log.AppendLine($"FAILED: Opus frame {f} gave {pcm.Length} bytes");
                    return false;
                }
                if (f < 10) continue; // the decoder settles in
                for (int i = 0; i < pcm.Length; i += 2)
                {
                    short s = (short)(pcm[i] | (pcm[i + 1] << 8));
                    sum += (double)s * s;
                    count++;
                    if ((prev < 0) != (s < 0)) crossings++;
                    prev = s;
                }
            }
            double rms = Math.Sqrt(sum / count);
            double perSecond = crossings / (count / 48000.0);
            // the phone's own decoder gave rms 5650 and 880 crossings a second
            bool tone = Math.Abs(rms - 5650) < 5650 * 0.03 && Math.Abs(perSecond - 880) < 880 * 0.02;
            int concealed = rx.Conceal().Length + rx.Conceal().Length;
            int after = rx.Decode(Convert.FromBase64String(PhoneOpus[^1])).Length;
            rx.Reset();
            int fresh = rx.Decode(Convert.FromBase64String(PhoneOpus[0])).Length;
            bool ok = tone && concealed == 1920 && after == 960 && fresh == 960;
            log.AppendLine($"Opus: rms {rms:0}, {perSecond:0} crossings/s, concealment {concealed} bytes{(ok ? "" : " — FAILED")}");
            return ok;
        }
        catch (Exception e)
        {
            log.AppendLine($"FAILED: Opus — {e.GetType().Name}: {e.Message}");
            return false;
        }
    }

    /// <summary>
    /// Clicks every menu item in a few themes with the animations running and checks that the page really
    /// changes and ends fully visible. Every exception thrown meanwhile is written down, even the ones WPF
    /// swallows (a failing binding update does not show an error).
    /// </summary>
    private static bool NavCheck(MainWindow window, MainViewModel vm, string folder, StringBuilder log)
    {
        bool ok = true;
        var thrown = new StringBuilder();
        EventHandler<System.Runtime.ExceptionServices.FirstChanceExceptionEventArgs> spy = (_, e) =>
            thrown.AppendLine($"  {e.Exception.GetType().Name}: {e.Exception.Message}\n    {e.Exception.StackTrace?.Replace("\n", "\n    ")}");
        Motion.TestMode = false;
        Motion.ForceOn = true;
        AppDomain.CurrentDomain.FirstChanceException += spy;
        try
        {
            foreach (string theme in new[] { "dark", "glass", "xmas", "aero", "amber", "olive", "navy", "pixel" })
            {
                vm.PickThemeCommand.Execute(theme);
                vm.Page = "home";
                Wait(400);
                foreach (NavItem item in vm.NavItems.Skip(1).Append(vm.NavItems[0]))
                {
                    thrown.Clear();
                    // the old-launcher theme has tabs on top instead of the side menu
                    ListBox menu = theme == "olive" ? window.TabList : window.NavList;
                    if (!Click(menu, item)) log.AppendLine($"NAV {theme} → {item.Id}: no menu item to click");
                    Wait(500);
                    double opacity = window.PageHost.Opacity;
                    string selected = (menu.SelectedItem as NavItem)?.Id ?? "-";
                    bool good = vm.Page == item.Id && selected == item.Id && opacity > 0.99;
                    if (!good || thrown.Length > 0)
                    {
                        log.AppendLine($"NAV {theme} → {item.Id}: page={vm.Page} menu={selected} opacity={opacity:0.00} {(good ? "" : "FAILED")}");
                        if (thrown.Length > 0) log.Append(thrown);
                    }
                    if (!good)
                    {
                        ok = false;
                        Snap(window, folder, $"navfail-{theme}-{item.Id}");
                    }
                }
            }
        }
        finally
        {
            AppDomain.CurrentDomain.FirstChanceException -= spy;
            Motion.ForceOn = false;
            Motion.TestMode = true;
        }
        log.AppendLine(ok ? "menu clicks: OK" : "menu clicks: FAILED");
        return ok;
    }

    /// <summary>Cyrillic left on any page or dialog in English, minus what stays Ukrainian on purpose.</summary>
    private static bool UntranslatedCheck(MainWindow window, MainViewModel vm, StringBuilder log)
    {
        vm.LanguageForTest("en");
        var found = new SortedSet<string>();
        void ScanAll(string where)
        {
            window.UpdateLayout();
            Wait(80);
            var texts = new List<string>();
            Collect(window, texts);
            foreach (string t in texts)
            {
                string rest = t.Replace("Створено з допомогою Claude (Anthropic)", "").Replace("Українська", "")
                    .Replace($"«{AppVersion.Codename}»", "");
                if (rest.Any(c => c is >= 'А' and <= 'я' or 'І' or 'і' or 'Ї' or 'ї' or 'Є' or 'є' or 'Ґ' or 'ґ'))
                    found.Add($"{where}: {t.Replace("\n", " ")}");
            }
        }
        foreach (string page in new[] { "home", "phones", "sound", "conn", "look", "app", "help" })
        {
            vm.Page = page;
            ScanAll(page);
        }
        vm.Page = "home";
        vm.ResetWelcomeForTest();
        ScanAll("welcome");
        vm.ConnectForTest(true);
        ScanAll("connected");
        vm.ConnectForTest(false);
        vm.AskSyncForTest("summer");
        ScanAll("sync question");
        vm.SyncCancelCommand.Execute(null);
        vm.OpenUninstallForTest();
        ScanAll("uninstall");
        vm.CloseUninstallForTest();
        foreach (string f in found) log.AppendLine("untranslated: " + f);
        log.AppendLine(found.Count == 0 ? "translations on screen: OK" : $"translations on screen: {found.Count} left in Ukrainian");
        return found.Count == 0;
    }

    /// <summary>All texts in the window: the logical tree (also hidden parts) and the visual tree (item templates).</summary>
    private static void Collect(DependencyObject root, List<string> texts)
    {
        var seen = new HashSet<DependencyObject>();
        void Text(object? o)
        {
            if (o is string s && s.Length > 0) texts.Add(s);
        }
        void Walk(DependencyObject d)
        {
            if (!seen.Add(d)) return;
            switch (d)
            {
                case TextBlock tb:
                    Text(tb.Text);
                    break;
                case System.Windows.Documents.Run run:
                    Text(run.Text);
                    break;
                case HeaderedContentControl h:
                    Text(h.Header);
                    Text(h.Content);
                    break;
                case ContentControl cc:
                    Text(cc.Content);
                    break;
            }
            if (d is FrameworkElement fe) Text(fe.ToolTip);
            foreach (object child in LogicalTreeHelper.GetChildren(d))
            {
                if (child is DependencyObject c) Walk(c);
                else Text(child);
            }
            if (d is Visual or System.Windows.Media.Media3D.Visual3D)
            {
                for (int i = 0; i < VisualTreeHelper.GetChildrenCount(d); i++) Walk(VisualTreeHelper.GetChild(d, i));
            }
        }
        Walk(root);
    }

    /// <summary>A left click on a menu item, the way the mouse delivers it.</summary>
    private static bool Click(ListBox menu, NavItem item)
    {
        if (menu.ItemContainerGenerator.ContainerFromItem(item) is not ListBoxItem box) return false;
        int time = Environment.TickCount;
        box.RaiseEvent(new MouseButtonEventArgs(Mouse.PrimaryDevice, time, MouseButton.Left) { RoutedEvent = UIElement.PreviewMouseLeftButtonDownEvent });
        box.RaiseEvent(new MouseButtonEventArgs(Mouse.PrimaryDevice, time, MouseButton.Left) { RoutedEvent = UIElement.MouseLeftButtonDownEvent });
        box.RaiseEvent(new MouseButtonEventArgs(Mouse.PrimaryDevice, time, MouseButton.Left) { RoutedEvent = UIElement.MouseLeftButtonUpEvent });
        return true;
    }

    /// <summary>Lets the app run (render, animate, handle input) for a while.</summary>
    private static void Wait(int ms)
    {
        var frame = new DispatcherFrame();
        var timer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(ms) };
        timer.Tick += (_, _) =>
        {
            timer.Stop();
            frame.Continue = false;
        };
        timer.Start();
        Dispatcher.PushFrame(frame);
    }

    private static IEnumerable<T> Descendants<T>(DependencyObject root) where T : DependencyObject
    {
        for (int i = 0; i < VisualTreeHelper.GetChildrenCount(root); i++)
        {
            DependencyObject child = VisualTreeHelper.GetChild(root, i);
            if (child is T match) yield return match;
            foreach (T deeper in Descendants<T>(child)) yield return deeper;
        }
    }

    private static void Snap(Window window, string folder, string name)
    {
        // let bindings, layout and the first frame of animations settle
        window.UpdateLayout();
        window.Dispatcher.Invoke(() => { }, DispatcherPriority.ApplicationIdle);
        window.UpdateLayout();

        var root = (FrameworkElement)window.Content;
        int w = Math.Max(1, (int)Math.Ceiling(root.ActualWidth));
        int h = Math.Max(1, (int)Math.Ceiling(root.ActualHeight));
        var visual = new DrawingVisual();
        using (DrawingContext dc = visual.RenderOpen())
        {
            dc.DrawRectangle(window.Background, null, new Rect(0, 0, w, h));
            // exactly the window's own area, whatever its children paint outside it
            var brush = new VisualBrush(root)
            {
                ViewboxUnits = BrushMappingMode.Absolute,
                Viewbox = new Rect(0, 0, w, h),
                Stretch = Stretch.None,
                AlignmentX = AlignmentX.Left,
                AlignmentY = AlignmentY.Top,
            };
            dc.DrawRectangle(brush, null, new Rect(0, 0, w, h));
        }
        var bitmap = new RenderTargetBitmap(w, h, 96, 96, PixelFormats.Pbgra32);
        bitmap.Render(visual);
        var png = new PngBitmapEncoder();
        png.Frames.Add(BitmapFrame.Create(bitmap));
        using FileStream file = File.Create(Path.Combine(folder, name + ".png"));
        png.Save(file);
    }
}
