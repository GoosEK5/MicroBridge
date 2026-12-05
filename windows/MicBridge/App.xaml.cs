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

    private Mutex? _mutex;
    private EventWaitHandle? _showEvent;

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
        if (!isFirst && updated)
        {
            // Restarted by an update: the old copy is closing, wait for it.
            try { isFirst = _mutex.WaitOne(TimeSpan.FromSeconds(20)); }
            catch (AbandonedMutexException) { isFirst = true; }
        }
        if (!isFirst)
        {
            // Already running: ask the first copy to show its window and quit.
            try
            {
                using EventWaitHandle ev = EventWaitHandle.OpenExisting(ShowEventName);
                ev.Set();
            }
            catch (Exception) { }
            Shutdown();
            return;
        }
        EventWaitHandle showEvent = new(false, EventResetMode.AutoReset, ShowEventName);
        _showEvent = showEvent;

        base.OnStartup(e);
        DispatcherUnhandledException += (_, args) =>
        {
            MessageBox.Show(args.Exception.Message, "MicBridge — помилка", MessageBoxButton.OK, MessageBoxImage.Error);
            args.Handled = true;
        };

        AppSettings settings = AppSettings.Load();
        ThemeManager.Apply(settings.Theme);
        var vm = new MainViewModel(settings);
        var window = new MainWindow(vm);
        MainWindow = window;
        vm.Start();

        bool minimized = !updated && (e.Args.Any(a => a == "--minimized") || settings.StartMinimized);
        if (!minimized) window.Show();

        new Thread(() =>
        {
            while (showEvent.WaitOne())
            {
                try { Dispatcher.Invoke(window.ShowFromTray); }
                catch (Exception) { return; }
            }
        })
        { IsBackground = true, Name = "MicBridge single instance" }.Start();
    }

    protected override void OnExit(ExitEventArgs e)
    {
        _showEvent?.Dispose();
        try { _mutex?.ReleaseMutex(); } catch (Exception) { }
        _mutex?.Dispose();
        base.OnExit(e);
    }
}
