using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Linq;
using System.Threading.Tasks;
using System.Windows.Input;
using System.Windows.Threading;
using MicBridge.Audio;
using MicBridge.Net;
using MicBridge.Services;

namespace MicBridge.ViewModels;

public sealed class MainViewModel : ObservableObject, IDisposable
{
    private const double MeterFloorDb = -60;

    private readonly AppSettings _s;
    private readonly AudioEngine _audio = new();
    private readonly NetServer _server = new();
    private readonly Dispatcher _ui = Dispatcher.CurrentDispatcher;
    private readonly DispatcherTimer _meterTimer;
    private readonly DispatcherTimer _usbTimer;
    private readonly DispatcherTimer _saveTimer;
    private readonly Dictionary<string, DateTime> _reversedAt = new();
    private readonly DispatcherTimer _deviceTimer;
    private readonly DeviceWatcher? _deviceWatcher;

    private string? _adbPath;
    private bool _usbBusy;
    private bool _suppressDeviceChange;
    private double _shownLevel;
    private int _statsTick;
    private long _prevReceived;
    private long _prevLost;
    private volatile bool _phoneMutedFlag;
    private string _connAddress = "";

    public MainViewModel(AppSettings settings)
    {
        _s = settings;
        _gainDb = settings.GainDb;
        _highPass = settings.HighPass;
        _gateEnabled = settings.Gate;
        _gateThresholdDb = settings.GateThresholdDb;
        _bufferMs = settings.BufferMs;
        _monitor = settings.Monitor;
        _autoUsb = settings.AutoUsb;
        _closeToTray = settings.CloseToTray;
        _startMinimized = settings.StartMinimized;
        _autostart = SystemIntegration.IsAutostartEnabled();
        _theme = ThemeManager.Normalize(settings.Theme);

        _audio.Dsp.GainDb = (float)_gainDb;
        _audio.Dsp.HighPassEnabled = _highPass;
        _audio.Dsp.GateEnabled = _gateEnabled;
        _audio.Dsp.GateThresholdDb = (float)_gateThresholdDb;
        _audio.SetBufferMs((int)_bufferMs);
        _audio.OutputFailed += msg => _ui.InvokeAsync(() =>
        {
            OutputError = "Пристрій виводу зупинився: " + msg;
            ScheduleDeviceRefresh();
        });

        _server.Connected += info => _ui.InvokeAsync(() => OnConnected(info));
        _server.Disconnected += () => _ui.InvokeAsync(OnDisconnected);
        _server.AudioReceived += OnAudio;

        ToggleMuteCommand = new RelayCommand(() => IsMuted = !IsMuted);
        RefreshDevicesCommand = new RelayCommand(() => RefreshDevices(force: true));
        DownloadCableCommand = new RelayCommand(() => SystemIntegration.OpenUrl("https://vb-audio.com/Cable/"));
        OpenSoundSettingsCommand = new RelayCommand(SystemIntegration.OpenRecordingDevices);
        FirewallCommand = new RelayCommand(async () => await AddFirewallRule());
        ConnectUsbCommand = new RelayCommand(async () => await UsbTick(force: true));
        BrowseAdbCommand = new RelayCommand(BrowseAdb);
        DownloadAdbCommand = new RelayCommand(() =>
            SystemIntegration.OpenUrl("https://developer.android.com/tools/releases/platform-tools"));

        _meterTimer = new DispatcherTimer(DispatcherPriority.Render) { Interval = TimeSpan.FromMilliseconds(33) };
        _meterTimer.Tick += (_, _) => OnMeterTick();
        _usbTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(3) };
        _usbTimer.Tick += async (_, _) => await UsbTick(force: false);
        // Windows tells us when audio devices appear or disappear (VB-Cable installed,
        // headphones plugged in): refresh the list shortly after, without restarting the sound.
        _deviceTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(800) };
        _deviceTimer.Tick += (_, _) =>
        {
            _deviceTimer.Stop();
            RefreshDevices(force: false);
            if (_monitor) ApplyMonitor();
        };
        try
        {
            _deviceWatcher = new DeviceWatcher();
            _deviceWatcher.Changed += () => _ui.InvokeAsync(ScheduleDeviceRefresh);
        }
        catch (Exception)
        {
            _deviceWatcher = null; // the manual refresh button still works
        }

        _saveTimer = new DispatcherTimer { Interval = TimeSpan.FromMilliseconds(600) };
        _saveTimer.Tick += (_, _) =>
        {
            _saveTimer.Stop();
            _s.Save();
        };
    }

    public void Start()
    {
        try
        {
            _server.Start();
            ServerError = null;
        }
        catch (Exception ex)
        {
            ServerError = $"Не вдалося відкрити порт {Protocol.Port}: {ex.Message}";
        }

        RefreshDevices(force: true);
        LocalAddresses = string.Join("   ", SystemIntegration.GetLocalIPv4());
        RefreshAdb();
        UpdateConnectionTexts();
        _meterTimer.Start();
        _usbTimer.Start();
        _ = UsbTick(force: true);
    }

    // ================================================================== connection

    private bool _isConnected;
    public bool IsConnected { get => _isConnected; private set => Set(ref _isConnected, value); }

    private bool _isUsbConnection;
    public bool IsUsbConnection { get => _isUsbConnection; private set => Set(ref _isUsbConnection, value); }

    private string _statusTitle = "";
    public string StatusTitle { get => _statusTitle; private set => Set(ref _statusTitle, value); }

    private string _statusSubtitle = "";
    public string StatusSubtitle { get => _statusSubtitle; private set => Set(ref _statusSubtitle, value); }

    private string _connectionBadge = "";
    public string ConnectionBadge { get => _connectionBadge; private set => Set(ref _connectionBadge, value); }

    private bool _phoneMuted;
    public bool PhoneMuted { get => _phoneMuted; private set => Set(ref _phoneMuted, value); }

    private string _statsText = "";
    public string StatsText { get => _statsText; private set => Set(ref _statsText, value); }

    private string? _serverError;
    public string? ServerError { get => _serverError; private set => Set(ref _serverError, value); }

    private string _localAddresses = "";
    public string LocalAddresses { get => _localAddresses; private set => Set(ref _localAddresses, value); }

    /// <summary>Raised when the tray tooltip or mute state should be refreshed.</summary>
    public event Action? TrayStateChanged;

    public string TrayText => IsMuted
        ? "MicBridge — мікрофон вимкнено"
        : IsConnected ? $"MicBridge — {StatusTitle}" : "MicBridge — чекаю на телефон";

    private void OnAudio(ReadOnlySpan<byte> pcm, bool phoneMuted)
    {
        _audio.PushPcm(pcm);
        _phoneMutedFlag = phoneMuted;
    }

    private void OnConnected(ClientInfo info)
    {
        bool newSession = !IsConnected || info.IsUsb != IsUsbConnection || info.Address != _connAddress;
        if (newSession)
        {
            _audio.ClearBuffers();
            _server.ResetStats();
            _prevReceived = 0;
            _prevLost = 0;
        }
        IsConnected = true;
        IsUsbConnection = info.IsUsb;
        _connAddress = info.Address;
        _phoneName = info.Name;
        UpdateConnectionTexts();
    }

    private void OnDisconnected()
    {
        IsConnected = false;
        PhoneMuted = false;
        _audio.ClearBuffers();
        UpdateConnectionTexts();
    }

    private string _phoneName = "";

    private void UpdateConnectionTexts()
    {
        if (IsConnected)
        {
            StatusTitle = string.IsNullOrWhiteSpace(_phoneName) ? "Телефон підключено" : _phoneName;
            StatusSubtitle = IsUsbConnection ? "Підключено через USB" : $"Підключено через Wi‑Fi · {_connAddress}";
            ConnectionBadge = IsUsbConnection ? "USB" : "Wi‑Fi";
        }
        else
        {
            StatusTitle = "Чекаю на телефон";
            StatusSubtitle = "Відкрий MicBridge на телефоні й натисни на мікрофон";
            ConnectionBadge = "";
            StatsText = "";
        }
        OnPropertyChanged(nameof(TrayText));
        TrayStateChanged?.Invoke();
    }

    // ================================================================== meter

    private double _level;
    public double Level { get => _level; private set => Set(ref _level, value); }

    private double _levelRemainder = 1;
    public double LevelRemainder { get => _levelRemainder; private set => Set(ref _levelRemainder, value); }

    private bool _gateOpen = true;
    public bool GateOpen { get => _gateOpen; private set => Set(ref _gateOpen, value); }

    public double GateMarker => (GateThresholdDb - MeterFloorDb) / -MeterFloorDb;

    private void OnMeterTick()
    {
        float peak = _audio.Dsp.TakePeak();
        double db = peak > 1e-6 ? 20 * Math.Log10(peak) : -120;
        double target = Math.Clamp((db - MeterFloorDb) / -MeterFloorDb, 0, 1);
        _shownLevel = target >= _shownLevel ? target : Math.Max(target, _shownLevel - 0.03);
        Level = _shownLevel;
        LevelRemainder = 1 - _shownLevel;
        GateOpen = _audio.Dsp.GateOpen;
        PhoneMuted = IsConnected && _phoneMutedFlag;

        if (++_statsTick >= 30)
        {
            _statsTick = 0;
            if (IsConnected)
            {
                long rec = _server.PacketsReceived;
                long lost = _server.PacketsLost;
                long dRec = rec - _prevReceived;
                long dLost = lost - _prevLost;
                _prevReceived = rec;
                _prevLost = lost;
                double lossPct = dRec + dLost > 0 ? 100.0 * dLost / (dRec + dLost) : 0;
                StatsText = $"Буфер {_audio.Buffer.BufferedMs} мс  ·  втрати {lossPct:0.#}%";
            }
        }
    }

    // ================================================================== mute

    private bool _isMuted;
    public bool IsMuted
    {
        get => _isMuted;
        set
        {
            if (!Set(ref _isMuted, value)) return;
            _audio.Dsp.Muted = value;
            _server.PcMuted = value;
            OnPropertyChanged(nameof(MuteButtonText));
            OnPropertyChanged(nameof(TrayText));
            TrayStateChanged?.Invoke();
        }
    }

    public string MuteButtonText => IsMuted ? "Увімкнути мікрофон" : "Вимкнути мікрофон";

    private string _hotkeyHint = "Ctrl+Alt+M";
    /// <summary>Shown on the mute button; says so when another program already uses the shortcut.</summary>
    public string HotkeyHint { get => _hotkeyHint; set => Set(ref _hotkeyHint, value); }

    // ================================================================== output device

    public ObservableCollection<OutputDevice> Devices { get; } = new();

    private OutputDevice? _selectedDevice;
    public OutputDevice? SelectedDevice
    {
        get => _selectedDevice;
        set
        {
            if (Set(ref _selectedDevice, value) && !_suppressDeviceChange) ApplyOutput();
        }
    }

    private bool _cableMissing;
    public bool CableMissing { get => _cableMissing; private set => Set(ref _cableMissing, value); }

    private string _outputHint = "";
    public string OutputHint { get => _outputHint; private set => Set(ref _outputHint, value); }

    private string? _outputError;
    public string? OutputError { get => _outputError; private set => Set(ref _outputError, value); }

    private void ScheduleDeviceRefresh()
    {
        _deviceTimer.Stop();
        _deviceTimer.Start();
    }

    private void RefreshDevices(bool force)
    {
        List<OutputDevice> list;
        try
        {
            list = AudioEngine.ListOutputs();
        }
        catch (Exception ex)
        {
            OutputError = "Не вдалося отримати список аудіопристроїв: " + ex.Message;
            return;
        }

        _suppressDeviceChange = true;
        Devices.Clear();
        foreach (OutputDevice d in list) Devices.Add(d);
        OutputDevice? pick = list.FirstOrDefault(d => d.Id == _s.OutputDeviceId) ?? list.FirstOrDefault(d => d.IsVirtualCable);
        SelectedDevice = pick;
        _suppressDeviceChange = false;

        CableMissing = !list.Any(d => d.IsVirtualCable);
        ApplyOutput(force);
    }

    private void ApplyOutput(bool force = true)
    {
        OutputDevice? d = _selectedDevice;
        if (d != null && _s.OutputDeviceId != d.Id)
        {
            _s.OutputDeviceId = d.Id;
            ScheduleSave();
        }

        // An automatic refresh leaves a device that is already playing alone (no audio gap).
        bool unchanged = !force && d != null && d.Id == _audio.OutputDeviceId && _audio.IsOutputActive;
        if (!unchanged)
        {
            bool ok = _audio.SetOutputDevice(d?.Id);
            OutputError = ok ? null : $"Не вдалося відкрити «{d?.Name}»: {_audio.LastError}";
        }

        if (d == null)
            OutputHint = "Вибери пристрій, куди подавати звук з телефона.";
        else if (d.IsVirtualCable)
            OutputHint = "У Discord, Zoom, OBS чи Telegram вибери мікрофон «CABLE Output (VB-Audio Virtual Cable)».";
        else
            OutputHint = "Звук іде на цей пристрій. Щоб інші програми бачили телефон як мікрофон, потрібен VB-Cable.";

        if (_monitor && !unchanged) ApplyMonitor();
    }

    // ================================================================== processing

    private double _gainDb;
    public double GainDb
    {
        get => _gainDb;
        set
        {
            if (!Set(ref _gainDb, Math.Round(value))) return;
            _audio.Dsp.GainDb = (float)_gainDb;
            _s.GainDb = _gainDb;
            ScheduleSave();
            OnPropertyChanged(nameof(GainText));
        }
    }

    public string GainText => GainDb > 0 ? $"+{GainDb:0} дБ" : $"{GainDb:0} дБ";

    private bool _highPass;
    public bool HighPass
    {
        get => _highPass;
        set
        {
            if (!Set(ref _highPass, value)) return;
            _audio.Dsp.HighPassEnabled = value;
            _s.HighPass = value;
            ScheduleSave();
        }
    }

    private bool _gateEnabled;
    public bool GateEnabled
    {
        get => _gateEnabled;
        set
        {
            if (!Set(ref _gateEnabled, value)) return;
            _audio.Dsp.GateEnabled = value;
            _s.Gate = value;
            ScheduleSave();
        }
    }

    private double _gateThresholdDb;
    public double GateThresholdDb
    {
        get => _gateThresholdDb;
        set
        {
            if (!Set(ref _gateThresholdDb, Math.Round(value))) return;
            _audio.Dsp.GateThresholdDb = (float)_gateThresholdDb;
            _s.GateThresholdDb = _gateThresholdDb;
            ScheduleSave();
            OnPropertyChanged(nameof(GateThresholdText));
            OnPropertyChanged(nameof(GateMarker));
        }
    }

    public string GateThresholdText => $"{GateThresholdDb:0} дБ";

    private double _bufferMs;
    public double BufferMs
    {
        get => _bufferMs;
        set
        {
            if (!Set(ref _bufferMs, Math.Round(value / 5) * 5)) return;
            _audio.SetBufferMs((int)_bufferMs);
            _s.BufferMs = _bufferMs;
            ScheduleSave();
            OnPropertyChanged(nameof(BufferText));
        }
    }

    public string BufferText => $"{BufferMs:0} мс";

    private bool _monitor;
    public bool Monitor
    {
        get => _monitor;
        set
        {
            if (!Set(ref _monitor, value)) return;
            _s.Monitor = value;
            ScheduleSave();
            ApplyMonitor();
        }
    }

    private string? _monitorNote;
    public string? MonitorNote { get => _monitorNote; private set => Set(ref _monitorNote, value); }

    private void ApplyMonitor()
    {
        bool ok = _audio.SetMonitor(_monitor);
        MonitorNote = _monitor && !ok
            ? "Не вдалося увімкнути: динаміки за замовчуванням збігаються з вибраним виходом або недоступні."
            : null;
    }

    // ================================================================== USB / ADB

    private bool _adbFound;
    public bool AdbFound { get => _adbFound; private set => Set(ref _adbFound, value); }

    private string _adbStatus = "";
    public string AdbStatus { get => _adbStatus; private set => Set(ref _adbStatus, value); }

    private bool _autoUsb;
    public bool AutoUsb
    {
        get => _autoUsb;
        set
        {
            if (!Set(ref _autoUsb, value)) return;
            _s.AutoUsb = value;
            ScheduleSave();
            if (value) _ = UsbTick(force: true);
        }
    }

    private void RefreshAdb()
    {
        _adbPath = Adb.Find(_s.AdbPath);
        AdbFound = _adbPath != null;
        AdbStatus = AdbFound
            ? "ADB готовий. Підключи телефон кабелем."
            : "ADB не знайдено. Завантаж Platform Tools і розпакуй папку platform-tools поруч з MicBridge.exe, або вкажи adb.exe вручну.";
    }

    private void BrowseAdb()
    {
        var dialog = new Microsoft.Win32.OpenFileDialog
        {
            Title = "Де лежить adb.exe?",
            Filter = "adb.exe|adb.exe|Програми (*.exe)|*.exe",
        };
        if (dialog.ShowDialog() != true) return;
        _s.AdbPath = dialog.FileName;
        _s.Save();
        RefreshAdb();
        _ = UsbTick(force: true);
    }

    private async Task UsbTick(bool force)
    {
        if (_usbBusy) return;
        if (!force && !AutoUsb) return;
        if (_adbPath == null)
        {
            if (force) RefreshAdb();
            if (_adbPath == null) return;
        }
        // Nothing to do while the phone is already streaming over USB.
        if (!force && IsConnected && IsUsbConnection) return;
        string adb = _adbPath;

        _usbBusy = true;
        try
        {
            List<AdbDevice> devices = await Adb.GetDevicesAsync(adb);
            List<AdbDevice> ready = devices.Where(d => d.State == "device").ToList();

            foreach (AdbDevice d in ready)
            {
                // Repeated now and then, so the forwarding survives an adb restart.
                bool due = force || !_reversedAt.TryGetValue(d.Serial, out DateTime at) ||
                           DateTime.UtcNow - at > TimeSpan.FromSeconds(30);
                if (!due) continue;
                if (await Adb.ReverseAsync(adb, d.Serial, Protocol.Port)) _reversedAt[d.Serial] = DateTime.UtcNow;
                else _reversedAt.Remove(d.Serial);
            }
            foreach (string gone in _reversedAt.Keys.Where(serial => ready.All(d => d.Serial != serial)).ToList())
                _reversedAt.Remove(gone);

            if (devices.Any(d => d.State == "unauthorized"))
                AdbStatus = "На телефоні з'явився запит — дозволь налагодження по USB для цього ПК.";
            else if (ready.Count == 0)
                AdbStatus = devices.Count == 0
                    ? "Телефон по USB не знайдено. Підключи кабель і ввімкни «Налагодження по USB»."
                    : $"Телефон знайдено, але він ще не готовий ({devices[0].State}).";
            else if (_reversedAt.Count > 0)
                AdbStatus = $"USB готовий: {string.Join(", ", ready.Select(d => d.Model ?? d.Serial))}. На телефоні вибери режим USB.";
            else
                AdbStatus = "Не вдалося налаштувати переадресацію USB. Спробуй перепідключити кабель.";
        }
        catch (Exception ex)
        {
            AdbStatus = "Помилка ADB: " + ex.Message;
        }
        finally
        {
            _usbBusy = false;
        }
    }

    // ================================================================== firewall

    private string? _firewallStatus;
    public string? FirewallStatus { get => _firewallStatus; private set => Set(ref _firewallStatus, value); }

    private async Task AddFirewallRule()
    {
        bool ok = await SystemIntegration.AddFirewallRuleAsync();
        FirewallStatus = ok
            ? "Готово: брандмауер пропускає MicBridge."
            : "Правило не додано (потрібні права адміністратора).";
    }

    // ================================================================== app

    private bool _autostart;
    public bool Autostart
    {
        get => _autostart;
        set
        {
            try
            {
                SystemIntegration.SetAutostart(value);
                Set(ref _autostart, value);
            }
            catch (Exception)
            {
                OnPropertyChanged();
            }
        }
    }

    private bool _startMinimized;
    public bool StartMinimized
    {
        get => _startMinimized;
        set
        {
            if (!Set(ref _startMinimized, value)) return;
            _s.StartMinimized = value;
            ScheduleSave();
        }
    }

    private bool _closeToTray;
    public bool CloseToTray
    {
        get => _closeToTray;
        set
        {
            if (!Set(ref _closeToTray, value)) return;
            _s.CloseToTray = value;
            ScheduleSave();
        }
    }

    // ================================================================== theme

    private string _theme = ThemeManager.Dark;

    public bool IsDarkTheme
    {
        get => _theme == ThemeManager.Dark;
        set { if (value) SetTheme(ThemeManager.Dark); }
    }

    public bool IsLightTheme
    {
        get => _theme == ThemeManager.Light;
        set { if (value) SetTheme(ThemeManager.Light); }
    }

    public bool IsChristmasTheme
    {
        get => _theme == ThemeManager.Christmas;
        set { if (value) SetTheme(ThemeManager.Christmas); }
    }

    private void SetTheme(string theme)
    {
        if (_theme == theme) return;
        _theme = theme;
        ThemeManager.Apply(theme);
        _s.Theme = theme;
        ScheduleSave();
        OnPropertyChanged(nameof(IsDarkTheme));
        OnPropertyChanged(nameof(IsLightTheme));
        OnPropertyChanged(nameof(IsChristmasTheme));
    }

    public AppSettings Settings => _s;

    public string VersionText => "MicBridge " + (typeof(MainViewModel).Assembly.GetName().Version?.ToString(3) ?? "");

    // ================================================================== commands

    public ICommand ToggleMuteCommand { get; }
    public ICommand RefreshDevicesCommand { get; }
    public ICommand DownloadCableCommand { get; }
    public ICommand OpenSoundSettingsCommand { get; }
    public ICommand FirewallCommand { get; }
    public ICommand ConnectUsbCommand { get; }
    public ICommand BrowseAdbCommand { get; }
    public ICommand DownloadAdbCommand { get; }

    private void ScheduleSave()
    {
        _saveTimer.Stop();
        _saveTimer.Start();
    }

    public void Dispose()
    {
        _meterTimer.Stop();
        _usbTimer.Stop();
        _saveTimer.Stop();
        _deviceTimer.Stop();
        _deviceWatcher?.Dispose();
        _s.Save();
        _server.Dispose();
        _audio.Dispose();
    }
}
