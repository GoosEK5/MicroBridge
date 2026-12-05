using System;
using System.Diagnostics;
using System.IO;
using System.Text;
using System.Windows;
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

            Motion.TestMode = true; // still pictures; the connect shots below freeze each effect a third of the way
            ThemeManager.Apply(ThemeManager.Default);
            var vm = new MainViewModel(new AppSettings());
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
                vm.ConnectForTest(false);
            }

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
