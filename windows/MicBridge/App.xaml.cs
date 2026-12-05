using System;
using System.Linq;
using System.Threading;
using System.Windows;
using MicBridge.Services;
using MicBridge.ViewModels;

namespace MicBridge;

public partial class App : Application
{
    private const string MutexName = "MicBridge.SingleInstance";
    private const string ShowEventName = "MicBridge.ShowWindow";
    private const string UninstallEventName = "MicBridge.Uninstall";

    private Mutex? _mutex;
    private EventWaitHandle? _showEvent;
    private EventWaitHandle? _uninstallEvent;

    protected override void OnStartup(StartupEventArgs e)
    {
        if (e.Args.Length >= 2 && e.Args[0] == "--selftest")
        {
            base.OnStartup(e);
            SelfTest.Run(e.Args[1]);
            return;
        }
        _mutex = new Mutex(true, MutexName, out bool isFirst);
        bool updated = e.Args.Contains("--updated");
        bool uninstall = e.Args.Contains("--uninstall"); // from Windows' app list
        if (!isFirst && (updated || e.Args.Contains("--restart")))
        {
            // Restarted by an update: the old copy is closing, wait for it.
            try { isFirst = _mutex.WaitOne(TimeSpan.FromSeconds(20)); }
            catch (AbandonedMutexException) { isFirst = true; }
        }
        if (!isFirst)
        {
            // Already running: ask the first copy to show its window (or the uninstall question) and quit.
            try
            {
                using EventWaitHandle ev = EventWaitHandle.OpenExisting(uninstall ? UninstallEventName : ShowEventName);
                ev.Set();
            }
            catch (Exception) { }
            Shutdown();
            return;
        }
        EventWaitHandle showEvent = new(false, EventResetMode.AutoReset, ShowEventName);
        EventWaitHandle uninstallEvent = new(false, EventResetMode.AutoReset, UninstallEventName);
        _showEvent = showEvent;
        _uninstallEvent = uninstallEvent;

        base.OnStartup(e);
        DispatcherUnhandledException += (_, args) =>
        {
            MessageBox.Show(args.Exception.Message, Tr.T("MicBridge — помилка"), MessageBoxButton.OK, MessageBoxImage.Error);
            args.Handled = true;
        };

        AppSettings settings = AppSettings.Load();
        Translator.Instance.Apply(settings.Language); // before any text is made
        ThemeManager.Apply(settings.Theme);
        var vm = new MainViewModel(settings);
        var window = new MainWindow(vm);
        MainWindow = window;
        vm.Start();

        bool minimized = !updated && !uninstall && (e.Args.Any(a => a == "--minimized") || settings.StartMinimized);
        if (!minimized) window.Show();
        if (uninstall) vm.OpenUninstall();

        new Thread(() =>
        {
            var handles = new WaitHandle[] { showEvent, uninstallEvent };
            while (true)
            {
                int which = WaitHandle.WaitAny(handles);
                try
                {
                    Dispatcher.Invoke(() =>
                    {
                        window.ShowFromTray();
                        if (which == 1) vm.OpenUninstall();
                    });
                }
                catch (Exception) { return; }
            }
        })
        { IsBackground = true, Name = "MicBridge single instance" }.Start();
    }

    protected override void OnExit(ExitEventArgs e)
    {
        _showEvent?.Dispose();
        _uninstallEvent?.Dispose();
        try { _mutex?.ReleaseMutex(); } catch (Exception) { }
        _mutex?.Dispose();
        base.OnExit(e);
    }
}
