using System;
using System.Collections.Generic;
using System.Collections.ObjectModel;
using System.Diagnostics;
using System.Linq;
using System.Text;
using System.Threading.Tasks;
using System.Windows;
using System.Windows.Input;
using System.Windows.Media;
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
    private readonly DispatcherTimer _updateTimer;
    private readonly DeviceWatcher? _deviceWatcher;

    private string? _adbPath;
    private bool _usbBusy;
    private bool _suppressDeviceChange;
    private double _shownLevel;
    private long _lastStatsAt;
    private bool _uiActive = true;
    private long _prevReceived;
    private long _prevLost;
    private long _prevRecovered;
    private volatile bool _phoneMutedFlag;
    private volatile bool _phoneCallFlag;
    private string _connAddress = "";

    public MainViewModel(AppSettings settings)
    {
        _s = settings;
        _gainDb = settings.GainDb;
        _highPass = settings.HighPass;
        _gateEnabled = settings.Gate;
        // Older versions allowed −10 dB, which chops every word; keep it in the safe range.
        _gateThresholdDb = Math.Clamp(settings.GateThresholdDb, Dsp.GateMinDb, Dsp.GateMaxDb);
        _bufferMs = settings.BufferMs;
        _monitor = settings.Monitor;
        _autoUsb = settings.AutoUsb;
        _closeToTray = settings.CloseToTray;
        _animationsOff = settings.AnimationsOff;
        Motion.UserOff = _animationsOff;
        _warnWhenMicLost = settings.WarnWhenMicLost;
        _startMinimized = settings.StartMinimized;
        _autostart = SystemIntegration.IsAutostartEnabled();
        // the language first: every text below is made in it
        Translator.Instance.Apply(settings.Language);
        Translator.Instance.Changed += OnLanguageChanged;
        _theme = ThemeManager.Normalize(settings.Theme);
        ThemeOptions = ThemeManager.All.Select(t => new ThemeOption(t) { IsSelected = t.Id == _theme }).ToList();
        NavItems = BuildNavItems();
        GoCommand = new ParamCommand(id =>
        {
            if (NavItems.Any(n => n.Id == id)) Page = id;
        });
        PickThemeCommand = new ParamCommand(PickTheme);
        SyncBothCommand = new RelayCommand(() => AnswerSync(both: true));
        SyncLocalCommand = new RelayCommand(() => AnswerSync(both: false));
        SyncCancelCommand = new RelayCommand(() =>
        {
            SetPendingTheme(null);
            SetPendingLanguage(null);
        });
        OpenUninstallCommand = new RelayCommand(OpenUninstall);
        ConfirmUninstallCommand = new RelayCommand(async () => await RunUninstall(retry: false));
        RetryUninstallCommand = new RelayCommand(async () => await RunUninstall(retry: true));
        SkipAdminUninstallCommand = new RelayCommand(async () => await FinishUninstall(adminDone: false));
        CancelUninstallCommand = new RelayCommand(CancelUninstall);
        CloseAfterUninstallCommand = new RelayCommand(() => UninstallFinished?.Invoke());
        SkipWelcomeCommand = new RelayCommand(() =>
        {
            _welcomeSkipped = true;
            RaiseSummary();
        });

        _audio.Dsp.GainDb = (float)_gainDb;
        _audio.Dsp.HighPassEnabled = _highPass;
        _audio.Dsp.GateEnabled = _gateEnabled;
        _audio.Dsp.GateThresholdDb = (float)_gateThresholdDb;
        _audio.SetBufferMs((int)_bufferMs);
        _audio.OutputFailed += msg => _ui.InvokeAsync(() =>
        {
            OutputErrorText = Tr.L("Пристрій виводу зупинився: {0}", msg);
            ScheduleDeviceRefresh();
        });

        _server.Connected += info => _ui.InvokeAsync(() => OnConnected(info));
        _server.Disconnected += unexpected => _ui.InvokeAsync(() => OnDisconnected(unexpected));
        _server.AudioReceived += OnAudio;
        _server.BatteryReceived += (level, charging) => _ui.InvokeAsync(() => UpdateBattery(level, charging));
        _server.PrefReceived += (key, value) => _ui.InvokeAsync(() => OnPrefFromPhone(key, value));
        _server.MuteReceived += muted => _ui.InvokeAsync(() =>
        {
            _applyingRemoteMute = true;
            IsMuted = muted;
            _applyingRemoteMute = false;
        });
        _server.PairingRequested += (phone, oldKey) => _ui.InvokeAsync(() =>
        {
            BuildQr();
            ShowPairing = true;
            PairingBanner = oldKey
                ? Tr.T("«{0}» має старий ключ. Відскануй цей QR-код телефоном ще раз.", phone)
                : Tr.T("«{0}» хоче підключитися — відскануй цей QR-код телефоном.", phone);
            if (!ShowWelcome) Page = "phones"; // the first-run page already shows the QR code
            Attention?.Invoke();
        });

        // Pairing key: made once, kept in the settings, shown as a QR code.
        _key = PairingKey.FromCode(settings.PairingCode) ?? PairingKey.Generate();
        if (settings.PairingCode != _key.Code)
        {
            settings.PairingCode = _key.Code;
            settings.Save();
        }
        _server.SetKey(_key);
        _server.RequirePairing = settings.RequirePairing;
        _requirePairing = settings.RequirePairing;
        _showPairing = !settings.PairedOnce;

        _noiseSuppression = settings.NoiseSuppression && Rnnoise.IsAvailable;
        _audio.Dsp.NoiseSuppression = _noiseSuppression;
        _server.PcDenoises = _noiseSuppression;
        _denoiseStrength = Math.Clamp(settings.DenoiseStrength, 0, 100);
        _audio.Dsp.DenoiseStrength = (float)(_denoiseStrength / 100);
        _voiceCloser = settings.VoiceCloser;
        _audio.Dsp.VoiceCloser = _voiceCloser;
        TogglePairingCommand = new RelayCommand(() =>
        {
            if (!ShowPairing) BuildQr();
            ShowPairing = !ShowPairing;
        });
        ResetPairingCommand = new RelayCommand(ResetPairing);

        ToggleMuteCommand = new RelayCommand(() => IsMuted = !IsMuted);
        RefreshDevicesCommand = new RelayCommand(() => RefreshDevices(force: true));
        InstallCableCommand = new RelayCommand(async () => await InstallCable(), () => !_cableBusy);
        MakeDefaultMicCommand = new RelayCommand(MakeDefaultMic);
        OpenSoundSettingsCommand = new RelayCommand(SystemIntegration.OpenRecordingDevices);
        FixFirewallCommand = new RelayCommand(async () => await FixFirewall(), () => !_firewallBusy);
        ConnectUsbCommand = new RelayCommand(async () => await UsbTick(force: true));
        BrowseAdbCommand = new RelayCommand(BrowseAdb);
        DownloadAdbCommand = new RelayCommand(async () => await DownloadAdb(), () => !_adbBusy);
        ResetAudioCommand = new RelayCommand(ResetAudio);
        CheckUpdatesCommand = new RelayCommand(async () => await CheckUpdates(manual: true));
        OpenLicenceCommand = new RelayCommand(() => SystemIntegration.OpenUrl("https://github.com/GoosEK5/MicroBridge/blob/main/LICENSE"));
        UpdateActionCommand = new RelayCommand(async () => await UpdateAction());
        UpdateLaterCommand = new RelayCommand(UpdateLater);
        _autoUpdate = settings.AutoUpdate;
        // First look shortly after start (not to slow it down), then every 6 hours.
        _updateTimer = new DispatcherTimer { Interval = TimeSpan.FromSeconds(20) };
        _updateTimer.Tick += async (_, _) =>
        {
            _updateTimer.Interval = TimeSpan.FromHours(6);
            Updater.Cleanup(); // the old exe is unlocked by now
            if (_autoUpdate) await CheckUpdates(manual: false);
        };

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
        Uninstaller.Register(); // MicBridge in Windows' app list, removable from there too
        try
        {
            _server.Start();
            ServerErrorText = null;
        }
        catch (Exception ex)
        {
            ServerErrorText = Tr.L("Не вдалося відкрити порт {0}: {1}", Protocol.Port, ex.Message);
        }

        RefreshDevices(force: true);
        BuildQr();
        LocalAddresses = string.Join("   ", SystemIntegration.GetLocalIPv4());
        _ = CheckFirewall();
        RefreshAdb();
        UpdateConnectionTexts();
        _meterTimer.Start();
        _usbTimer.Start();
        _ = UsbTick(force: true);

        Updater.Cleanup();
        if (_s.LastVersion != AppVersion.Number)
        {
            // Just updated: say so once, with what's new.
            if (_s.LastVersion != null && (AppVersion.CodeOf(_s.LastVersion) ?? 0) < AppVersion.Code)
            {
                _release = null;
                UpdateNotesText = _s.UpdateNotes;
                SetUpdatePhase(UpdatePhase.Updated);
            }
            _s.LastVersion = AppVersion.Number;
            _s.UpdateNotes = null;
            ScheduleSave();
        }
        if (Updater.Supported) _updateTimer.Start();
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
    public bool PhoneMuted
    {
        get => _phoneMuted;
        private set
        {
            if (Set(ref _phoneMuted, value)) OnPropertyChanged(nameof(StatusPill));
        }
    }

    private string _statsText = "";
    public string StatsText { get => _statsText; private set => Set(ref _statsText, value); }

    private LocText? _serverError;
    public string? ServerError => _serverError?.ToString();

    /// <summary>Kept as the text's key, so it reads right after a language change.</summary>
    private LocText? ServerErrorText
    {
        set
        {
            _serverError = value;
            OnPropertyChanged(nameof(ServerError));
        }
    }

    private string _localAddresses = "";
    public string LocalAddresses { get => _localAddresses; private set => Set(ref _localAddresses, value); }

    /// <summary>Raised when the tray tooltip or mute state should be refreshed.</summary>
    public event Action? TrayStateChanged;

    public string TrayText => IsMuted
        ? Tr.T("MicBridge — мікрофон вимкнено")
        : IsConnected ? $"MicBridge — {StatusTitle}" : Tr.T("MicBridge — чекаю на телефон");

    private void OnAudio(ReadOnlySpan<byte> pcm, byte flags)
    {
        _audio.PushPcm(pcm);
        _phoneMutedFlag = (flags & Protocol.FlagMuted) != 0;
        _phoneCallFlag = (flags & Protocol.FlagCall) != 0;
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
            _prevRecovered = 0;
        }
        IsConnected = true;
        IsUsbConnection = info.IsUsb;
        _connSecure = info.Secure;
        if (info.Secure)
        {
            // Paired and connected: the QR code is no longer needed on screen.
            ShowPairing = false;
            PairingBanner = null;
            if (!_s.PairedOnce)
            {
                _s.PairedOnce = true;
                ScheduleSave();
            }
        }
        _connAddress = info.Address;
        _phoneName = info.Name;
        UpdateConnectionTexts();
        if (_lostUnexpectedly)
        {
            _lostUnexpectedly = false;
            if (_warnWhenMicLost) Notify?.Invoke(Tr.T("Телефон знову на зв'язку — тебе чути."));
        }
    }

    // ================================================================== warnings: phone vanished, call on the phone

    private bool _lostUnexpectedly;
    private DateTime _lastLostWarning = DateTime.MinValue;

    private bool _warnWhenMicLost;
    public bool WarnWhenMicLost
    {
        get => _warnWhenMicLost;
        set
        {
            if (!Set(ref _warnWhenMicLost, value)) return;
            _s.WarnWhenMicLost = value;
            ScheduleSave();
        }
    }

    /// <summary>The phone vanished mid-stream (Wi‑Fi gone, battery dead, cable pulled): say so out loud.</summary>
    private void WarnMicLost()
    {
        _lostUnexpectedly = true;
        if (!_warnWhenMicLost || IsMuted) return;
        // a flapping network must not turn into a stream of notifications
        if ((DateTime.UtcNow - _lastLostWarning).TotalSeconds < 30) return;
        _lastLostWarning = DateTime.UtcNow;
        Notify?.Invoke(Tr.T("Телефон відключився — тебе зараз не чути. MicBridge під'єднає його сам, щойно телефон з'явиться."));
        try { System.Media.SystemSounds.Exclamation.Play(); }
        catch (Exception) { /* no sound device */ }
    }

    private bool _phoneInCall;
    /// <summary>A call rings or goes on on the phone: it sends silence and comes back by itself afterwards.</summary>
    public bool PhoneInCall
    {
        get => _phoneInCall;
        private set
        {
            if (!Set(ref _phoneInCall, value)) return;
            if (value && _warnWhenMicLost && !IsMuted)
                Notify?.Invoke(Tr.T("На телефоні дзвінок — мікрофон на паузі. Після дзвінка звук повернеться сам."));
            UpdateConnectionTexts();
            RaiseSummary();
        }
    }

    private void OnDisconnected(bool unexpected)
    {
        if (unexpected && IsConnected) WarnMicLost();
        // the flags of the last packet must not carry over to the next connection
        _phoneMutedFlag = false;
        _phoneCallFlag = false;
        PhoneInCall = false;
        IsConnected = false;
        PhoneMuted = false;
        PhoneBattery = null;
        PhoneBatteryLow = false;
        _batteryLevel = -1;
        HudBattery = "--";
        _audio.ClearBuffers();
        UpdateConnectionTexts();
    }

    private string _phoneName = "";

    private void UpdateConnectionTexts()
    {
        if (IsConnected)
        {
            StatusTitle = string.IsNullOrWhiteSpace(_phoneName) ? Tr.T("Телефон підключено") : _phoneName;
            StatusSubtitle = PhoneInCall
                ? Tr.T("На телефоні дзвінок — мікрофон на паузі, після дзвінка звук повернеться сам")
                : (IsUsbConnection ? Tr.T("Підключено через USB") : Tr.T("Підключено через Wi‑Fi · {0}", _connAddress)) +
                  (_connSecure ? Tr.T(" · зашифровано") : "");
            ConnectionBadge = IsUsbConnection ? "USB" : "Wi‑Fi";
        }
        else
        {
            StatusTitle = Tr.T("Чекаю на телефон");
            StatusSubtitle = Tr.T("Відкрий MicBridge на телефоні й натисни на мікрофон");
            ConnectionBadge = "";
            StatsText = "";
            HudBuffer = "--";
            HudLoss = "--";
        }
        OnPropertyChanged(nameof(TrayText));
        TrayStateChanged?.Invoke();
        RaiseSummary();
    }

    // ================================================================== meter

    private double _level;
    public double Level { get => _level; private set => Set(ref _level, value); }

    private double _levelRemainder = 1;
    public double LevelRemainder { get => _levelRemainder; private set => Set(ref _levelRemainder, value); }

    private bool _gateOpen = true;
    public bool GateOpen { get => _gateOpen; private set => Set(ref _gateOpen, value); }

    public double GateMarker => (GateThresholdDb - MeterFloorDb) / -MeterFloorDb;

    /// <summary>
    /// The window is on screen (not hidden in the tray, not minimized). Otherwise the meter is not
    /// drawn, so it ticks 4 times a second instead of 30 and lets the processor rest.
    /// </summary>
    public void SetUiActive(bool active)
    {
        if (_uiActive == active) return;
        _uiActive = active;
        _meterTimer.Interval = TimeSpan.FromMilliseconds(active ? 33 : 250);
        if (!active) Level = 0;
    }

    private void OnMeterTick()
    {
        float peak = _audio.Dsp.TakePeak();
        double db = peak > 1e-6 ? 20 * Math.Log10(peak) : -120;
        if (_uiActive)
        {
            double target = Math.Clamp((db - MeterFloorDb) / -MeterFloorDb, 0, 1);
            _shownLevel = target >= _shownLevel ? target : Math.Max(target, _shownLevel - 0.03);
            Level = _shownLevel;
            LevelRemainder = 1 - _shownLevel;
            GateOpen = _audio.Dsp.GateOpen;
        }
        PhoneMuted = IsConnected && _phoneMutedFlag && !IsMuted;
        PhoneInCall = IsConnected && _phoneCallFlag;
        if (db > _secondPeakDb) _secondPeakDb = db;

        // once a second, whatever the tick rate
        long nowMs = Environment.TickCount64;
        if (nowMs - _lastStatsAt >= 1000)
        {
            _lastStatsAt = nowMs;
            CheckSoundHealth();
            if (IsConnected)
            {
                long rec = _server.PacketsReceived;
                long lost = _server.PacketsLost;
                long recovered = _server.PacketsRecovered;
                long dRec = rec - _prevReceived;
                long dLost = lost - _prevLost;
                long dRecovered = recovered - _prevRecovered;
                _prevReceived = rec;
                _prevLost = lost;
                _prevRecovered = recovered;
                double lossPct = dRec + dLost > 0 ? 100.0 * dLost / (dRec + dLost) : 0;
                int bufTarget = _audio.Buffer.TargetMs;
                HudBuffer = Math.Max(bufTarget, _audio.Buffer.BufferedMs).ToString();
                HudLoss = lossPct.ToString("0");
                string rescued = dRecovered > 0 ? Tr.T("  ·  відновлено {0}", dRecovered) : "";
                StatsText = bufTarget > _bufferMs + 7
                    ? Tr.T("Буфер {0} мс — збільшено автоматично, бо мережа нестабільна  ·  втрати {1:0.#}%{2}", bufTarget, lossPct, rescued)
                    : Tr.T("Буфер {0} мс  ·  втрати {1:0.#}%{2}", _audio.Buffer.BufferedMs, lossPct, rescued);
            }
        }
    }

    // ================================================================== pairing

    private PairingKey _key;
    private bool _connSecure;
    private bool _applyingRemoteMute;

    /// <summary>Raised when a phone asks to pair, so the window can come to the front.</summary>
    public event Action? Attention;

    /// <summary>Short messages for the tray balloon (e.g. the phone's battery is low).</summary>
    public event Action<string>? Notify;

    public string PairingCodeDisplay => _key.DisplayCode;

    private ImageSource? _qrImage;
    public ImageSource? QrImage { get => _qrImage; private set => Set(ref _qrImage, value); }

    private bool _showPairing;
    public bool ShowPairing
    {
        get => _showPairing;
        set
        {
            if (Set(ref _showPairing, value)) OnPropertyChanged(nameof(PairingButtonText));
        }
    }

    public string PairingButtonText => ShowPairing ? Tr.T("Сховати QR-код") : Tr.T("Показати QR-код");

    private string? _pairingBanner;
    public string? PairingBanner { get => _pairingBanner; private set => Set(ref _pairingBanner, value); }

    private bool _requirePairing;
    public bool RequirePairing
    {
        get => _requirePairing;
        set
        {
            if (!Set(ref _requirePairing, value)) return;
            _server.RequirePairing = value;
            _s.RequirePairing = value;
            ScheduleSave();
        }
    }

    public ICommand TogglePairingCommand { get; }
    public ICommand ResetPairingCommand { get; }

    /// <summary>The QR code holds the key, this PC's name and its addresses: micbridge://pair?k=…&amp;n=…&amp;a=…&amp;p=…</summary>
    private void BuildQr()
    {
        string link = "micbridge://pair?k=" + _key.Code +
                      "&n=" + Uri.EscapeDataString(Environment.MachineName) +
                      "&a=" + string.Join(",", SystemIntegration.GetLocalIPv4()) +
                      "&p=" + Protocol.Port;
        try
        {
            QrImage = QrRenderer.Render(link);
        }
        catch (Exception)
        {
            QrImage = null; // the code under it still works
        }
    }

    private void ResetPairing()
    {
        MessageBoxResult answer = MessageBox.Show(
            Tr.T("Буде створено новий ключ. Усі телефони доведеться сполучити заново, а підключений зараз відключиться.\n\nПродовжити?"),
            Tr.T("Скинути ключ сполучення"), MessageBoxButton.YesNo, MessageBoxImage.Question);
        if (answer != MessageBoxResult.Yes) return;
        _key = PairingKey.Generate();
        _s.PairingCode = _key.Code;
        _s.Save();
        _server.SetKey(_key);
        OnPropertyChanged(nameof(PairingCodeDisplay));
        BuildQr();
        ShowPairing = true;
        PairingBanner = null;
    }

    // ================================================================== phone battery

    private string? _phoneBattery;
    public string? PhoneBattery { get => _phoneBattery; private set => Set(ref _phoneBattery, value); }

    private bool _phoneBatteryLow;
    public bool PhoneBatteryLow { get => _phoneBatteryLow; private set => Set(ref _phoneBatteryLow, value); }

    private bool _lowBatteryWarned;

    private void UpdateBattery(int level, bool charging)
    {
        if (!IsConnected || level > 100)
        {
            PhoneBattery = null;
            _batteryLevel = -1;
            HudBattery = "--";
            return;
        }
        PhoneBattery = Tr.T("Батарея телефона: {0} %", level) + (charging ? Tr.T(" · заряджається") : "");
        _batteryLevel = level;
        HudBattery = level.ToString();
        RaiseSummary();
        bool low = level <= 15 && !charging;
        PhoneBatteryLow = low;
        if (low && !_lowBatteryWarned)
        {
            _lowBatteryWarned = true;
            Notify?.Invoke(Tr.T("Телефон розряджається: {0} %. Підключи зарядку, щоб трансляція не обірвалася.", level));
        }
        if (!low && level > 20) _lowBatteryWarned = false;
    }

    // ================================================================== noise suppression

    private bool _noiseSuppression;
    public bool NoiseSuppression
    {
        get => _noiseSuppression;
        set
        {
            if (!Set(ref _noiseSuppression, value)) return;
            _audio.Dsp.NoiseSuppression = value;
            _server.PcDenoises = value; // the phone switches its own suppressor off while this one works
            _s.NoiseSuppression = value;
            ScheduleSave();
        }
    }

    private double _denoiseStrength;
    /// <summary>0..100 %: how much of RNNoise's result is used; less keeps the voice more natural.</summary>
    public double DenoiseStrength
    {
        get => _denoiseStrength;
        set
        {
            value = Math.Round(Math.Clamp(value, 0, 100));
            if (!Set(ref _denoiseStrength, value)) return;
            _audio.Dsp.DenoiseStrength = (float)(value / 100);
            _s.DenoiseStrength = value;
            OnPropertyChanged(nameof(DenoiseStrengthText));
            ScheduleSave();
        }
    }

    public string DenoiseStrengthText => Tr.T("{0:0} %", DenoiseStrength);

    private bool _voiceCloser;
    /// <summary>"Голос ближче": EQ, leveller and compressor.</summary>
    public bool VoiceCloser
    {
        get => _voiceCloser;
        set
        {
            if (!Set(ref _voiceCloser, value)) return;
            _audio.Dsp.VoiceCloser = value;
            _s.VoiceCloser = value;
            ScheduleSave();
        }
    }

    public bool NoiseSuppressionAvailable => Rnnoise.IsAvailable;

    public string? NoiseSuppressionNote => NoiseSuppressionAvailable
        ? null
        : Tr.T("Недоступно в цій збірці: немає бібліотеки RNNoise (її додає збірка на GitHub).");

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
            if (!_applyingRemoteMute) _server.SendMute(value);
            OnPropertyChanged(nameof(MuteButtonText));
            OnPropertyChanged(nameof(TrayText));
            TrayStateChanged?.Invoke();
            RaiseSummary();
        }
    }

    public string MuteButtonText => IsMuted ? Tr.T("Увімкнути мікрофон") : Tr.T("Вимкнути мікрофон");

    private LocText? _hotkeyHint;
    /// <summary>Shown on the mute button; says so when another program already uses the shortcut.</summary>
    public string HotkeyHint => _hotkeyHint?.ToString() ?? "Ctrl+Alt+M";

    /// <summary>The window sets it when Ctrl+Alt+M is taken by another program.</summary>
    public LocText? HotkeyHintText
    {
        set
        {
            _hotkeyHint = value;
            OnPropertyChanged(nameof(HotkeyHint));
        }
    }

    // ================================================================== output device

    public ObservableCollection<OutputDevice> Devices { get; } = new();

    private OutputDevice? _selectedDevice;
    public OutputDevice? SelectedDevice
    {
        get => _selectedDevice;
        set
        {
            if (!Set(ref _selectedDevice, value)) return;
            OnPropertyChanged(nameof(OutputDeviceName));
            if (!_suppressDeviceChange) ApplyOutput();
        }
    }

    private bool _cableMissing;
    public bool CableMissing
    {
        get => _cableMissing;
        private set
        {
            if (Set(ref _cableMissing, value)) OnPropertyChanged(nameof(SetupNeeded));
        }
    }

    /// <summary>The "Готовність" card shows while something the user must do once is missing.</summary>
    public bool SetupNeeded => CableMissing || FirewallBlocked;

    private bool _cableBusy;
    private LocText? _cableStatus = Tr.L("Безкоштовний драйвер: через нього Discord, Zoom та інші програми бачать телефон як мікрофон.");
    public string CableStatus => _cableStatus?.ToString() ?? "";

    /// <summary>Kept as the text's key, so it reads right after a language change.</summary>
    private LocText? CableStatusText
    {
        set
        {
            _cableStatus = value;
            OnPropertyChanged(nameof(CableStatus));
        }
    }

    private async Task InstallCable()
    {
        if (_cableBusy) return;
        _cableBusy = true;
        CommandManager.InvalidateRequerySuggested();
        try
        {
            CableStatusText = Tr.L("Завантажую VB-Cable з vb-audio.com…");
            string setup = await Installers.DownloadVbCableAsync();
            CableStatusText = Tr.L("Встановлюю… Підтверди запит Windows (і встановлення драйвера, якщо спитає).");
            int? code = await Installers.RunElevatedAsync(setup, "-i -h", hidden: false);
            if (code == null)
            {
                CableStatusText = Tr.L("Встановлення скасовано. Натисни «Встановити» ще раз, коли будеш готовий.");
                return;
            }
            await Task.Delay(1500);
            RefreshDevices(force: false);
            CableStatusText = CableMissing
                ? Tr.L("Майже готово: перезавантаж ПК, щоб Windows увімкнула VB-Cable.")
                : Tr.L("VB-Cable встановлено.");
        }
        catch (Exception ex)
        {
            CableStatusText = Tr.L("Не вдалося встановити автоматично ({0}). Можна вручну з vb-audio.com/Cable.", ex.Message);
        }
        finally
        {
            _cableBusy = false;
            CommandManager.InvalidateRequerySuggested();
        }
    }

    private string? _cableCaptureId;
    private bool _cableIsDefault;

    /// <summary>VB-Cable is there but another microphone is the Windows default.</summary>
    public bool CanMakeDefaultMic => _cableCaptureId != null && !_cableIsDefault;
    public bool CableIsDefaultMic => _cableCaptureId != null && _cableIsDefault;

    private void UpdateDefaultMicState()
    {
        try
        {
            (_cableCaptureId, _cableIsDefault) = DefaultMicrophone.GetState();
        }
        catch (Exception)
        {
            _cableCaptureId = null;
        }
        OnPropertyChanged(nameof(CanMakeDefaultMic));
        OnPropertyChanged(nameof(CableIsDefaultMic));
    }

    private void MakeDefaultMic()
    {
        if (_cableCaptureId != null && !DefaultMicrophone.SetDefault(_cableCaptureId))
            OutputErrorText = Tr.L("Не вдалося змінити мікрофон за замовчуванням. Зроби це в «Пристроях запису» Windows.");
        UpdateDefaultMicState();
    }

    private LocText? _outputHint;
    public string OutputHint => _outputHint?.ToString() ?? "";

    /// <summary>Kept as the text's key, so it reads right after a language change.</summary>
    private LocText? OutputHintText
    {
        set
        {
            _outputHint = value;
            OnPropertyChanged(nameof(OutputHint));
        }
    }

    private LocText? _outputError;
    public string? OutputError => _outputError?.ToString();

    /// <summary>Kept as the text's key, so it reads right after a language change.</summary>
    private LocText? OutputErrorText
    {
        set
        {
            _outputError = value;
            OnPropertyChanged(nameof(OutputError));
        }
    }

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
            OutputErrorText = Tr.L("Не вдалося отримати список аудіопристроїв: {0}", ex.Message);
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
        UpdateDefaultMicState();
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
            OutputErrorText = ok ? null : Tr.L("Не вдалося відкрити «{0}»: {1}", d?.Name, _audio.LastError);
        }

        if (d == null)
            OutputHintText = Tr.L("Вибери пристрій, куди подавати звук з телефона.");
        else if (d.IsVirtualCable)
            OutputHintText = Tr.L("У Discord, Zoom, OBS чи Telegram вибери мікрофон «CABLE Output (VB-Audio Virtual Cable)».");
        else
            OutputHintText = Tr.L("Звук іде на цей пристрій. Щоб інші програми бачили телефон як мікрофон, потрібен VB-Cable.");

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

    public string GainText => GainDb > 0 ? Tr.T("+{0:0} дБ", GainDb) : Tr.T("{0:0} дБ", GainDb);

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

    public string GateThresholdText => Tr.T("{0:0} дБ", GateThresholdDb);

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

    public string BufferText => Tr.T("{0:0} мс", BufferMs);

    // ================================================================== sound health

    private readonly Queue<double> _peaks = new();
    private double _secondPeakDb = -120;
    private DateTime _resetNoteUntil;

    /// <summary>A plain-words hint when the sound is likely to be bad (too quiet, chopped by the gate).</summary>
    private LocText? _audioHint;
    public string? AudioHint => _audioHint?.ToString();

    /// <summary>Kept as the text's key, so it reads right after a language change.</summary>
    private LocText? AudioHintText
    {
        set
        {
            _audioHint = value;
            OnPropertyChanged(nameof(AudioHint));
        }
    }

    public ICommand ResetAudioCommand { get; }

    /// <summary>Called about once a second: looks at the loudest moment of the last 10 seconds.</summary>
    private void CheckSoundHealth()
    {
        double second = _secondPeakDb;
        _secondPeakDb = -120;
        if (DateTime.UtcNow < _resetNoteUntil) return;

        bool listening = IsConnected && !IsMuted && !PhoneMuted && !PhoneInCall;
        if (!listening)
        {
            _peaks.Clear();
            AudioHintText = null;
            return;
        }
        _peaks.Enqueue(second);
        while (_peaks.Count > 10) _peaks.Dequeue();
        if (_peaks.Count < 10) return;

        double loudest = _peaks.Max();
        if (loudest < -55)
            AudioHintText = null; // silence or the noise suppression at work: nothing to say
        else if (_gateEnabled && loudest < _gateThresholdDb + 6)
            AudioHintText = Tr.L("Шумовий поріг вищий за твій голос — слова обрізаються й звучать як у робота. Посунь поріг лівіше або вимкни його.");
        else if (loudest < -32)
            AudioHintText = Tr.L("Голос дуже тихий. Додай підсилення тут або вибери на телефоні режим «Голос».");
        else
            AudioHintText = null;
    }

    /// <summary>Everything about the sound back to the defaults that work for most people.</summary>
    private void ResetAudio()
    {
        GainDb = 0;
        HighPass = true;
        GateEnabled = false;
        GateThresholdDb = -50;
        BufferMs = 40;
        Monitor = false;
        if (NoiseSuppressionAvailable) NoiseSuppression = true;
        DenoiseStrength = 90;
        VoiceCloser = true;
        OutputDevice? cable = Devices.FirstOrDefault(d => d.IsVirtualCable);
        if (cable != null && _selectedDevice?.Id != cable.Id) SelectedDevice = cable;
        _audio.ClearBuffers();
        _peaks.Clear();
        AudioHintText = Tr.L("Налаштування звуку скинуто до стандартних.");
        _resetNoteUntil = DateTime.UtcNow.AddSeconds(5);
    }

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
            ? Tr.T("Не вдалося увімкнути: динаміки за замовчуванням збігаються з вибраним виходом або недоступні.")
            : null;
    }

    // ================================================================== USB / ADB

    private bool _adbFound;
    public bool AdbFound { get => _adbFound; private set => Set(ref _adbFound, value); }

    private LocText? _adbStatus;
    public string AdbStatus => _adbStatus?.ToString() ?? "";

    /// <summary>Kept as the text's key, so it reads right after a language change.</summary>
    private LocText? AdbStatusText
    {
        set
        {
            _adbStatus = value;
            OnPropertyChanged(nameof(AdbStatus));
        }
    }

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

    /// <summary>Also called by the self-test, which never runs Start(): the USB card's status line.</summary>
    internal void RefreshAdb()
    {
        _adbPath = Adb.Find(_s.AdbPath);
        AdbFound = _adbPath != null;
        AdbStatusText = AdbFound
            ? Tr.L("ADB готовий. Підключи телефон кабелем.")
            : AutoUsb
                ? Tr.L("ADB ще немає. Він завантажиться сам, щойно підключиш кабелем телефон з увімкненим налагодженням по USB. Можна й одразу: «Завантажити ADB». Потрібен лише для USB; через Wi‑Fi все працює й так.")
                : Tr.L("ADB ще немає. Натисни «Завантажити ADB» — це кілька секунд. Потрібен лише для USB; через Wi‑Fi все працює й так.");
    }

    private bool _adbBusy;

    private async Task DownloadAdb(bool auto = false)
    {
        if (_adbBusy) return;
        _adbBusy = true;
        CommandManager.InvalidateRequerySuggested();
        try
        {
            AdbStatusText = auto
                ? Tr.L("Телефон під'єднано кабелем — завантажую ADB з сайту Google (близько 7 МБ)…")
                : Tr.L("Завантажую ADB з сайту Google (близько 7 МБ)…");
            string adb = await Installers.DownloadAdbAsync();
            _s.AdbPath = adb;
            _s.Save();
            RefreshAdb();
            await UsbTick(force: true);
        }
        catch (Exception ex)
        {
            AdbStatusText = Tr.L("Не вдалося завантажити ADB ({0}). Можна вручну: завантаж «SDK Platform-Tools for Windows» з developer.android.com/tools/releases/platform-tools і розпакуй теку platform-tools поруч із MicBridge.exe.", ex.Message);
        }
        finally
        {
            _adbBusy = false;
            CommandManager.InvalidateRequerySuggested();
        }
    }

    private void BrowseAdb()
    {
        var dialog = new Microsoft.Win32.OpenFileDialog
        {
            Title = Tr.T("Де лежить adb.exe?"),
            Filter = Tr.T("adb.exe|adb.exe|Програми (*.exe)|*.exe"),
        };
        if (dialog.ShowDialog() != true) return;
        _s.AdbPath = dialog.FileName;
        _s.Save();
        RefreshAdb();
        _ = UsbTick(force: true);
    }

    private int _usbSkip;
    private int _usbIdleChecks;
    private DateTime _adbAutoRetryAt;

    private async Task UsbTick(bool force)
    {
        if (_usbBusy) return;
        if (!force && !AutoUsb) return;
        if (_adbPath == null)
        {
            if (force) RefreshAdb();
            if (_adbPath == null)
            {
                // A phone with USB debugging on was plugged in: Windows already lists its ADB interface,
                // so fetch ADB without waiting for a click. No internet: try again in a minute.
                if (!_adbBusy && DateTime.UtcNow >= _adbAutoRetryAt && await Task.Run(UsbDevices.AdbInterfacePresent))
                {
                    await DownloadAdb(auto: true);
                    if (_adbPath == null) _adbAutoRetryAt = DateTime.UtcNow.AddMinutes(1);
                }
                return;
            }
        }
        // Nothing to do while the phone is already streaming over USB.
        if (!force && IsConnected && IsUsbConnection) return;
        // Every check starts adb.exe: while the phone streams over Wi‑Fi, or no phone has been on the
        // cable for a while, look every 12 s instead of every 3 s.
        if (!force && (IsConnected || _usbIdleChecks >= 5) && ++_usbSkip < 4) return;
        _usbSkip = 0;
        string adb = _adbPath;

        _usbBusy = true;
        try
        {
            List<AdbDevice> devices = await Adb.GetDevicesAsync(adb);
            List<AdbDevice> ready = devices.Where(d => d.State == "device").ToList();
            _usbIdleChecks = devices.Count == 0 ? _usbIdleChecks + 1 : 0;

            foreach (AdbDevice d in ready)
            {
                // Checked every few seconds: the forwarding is lost when adb or the phone's USB mode restarts.
                if (!force && _reversedAt.ContainsKey(d.Serial) && await Adb.HasReverseAsync(adb, d.Serial, Protocol.Port)) continue;
                if (await Adb.ReverseAsync(adb, d.Serial, Protocol.Port)) _reversedAt[d.Serial] = DateTime.UtcNow;
                else _reversedAt.Remove(d.Serial);
            }
            foreach (string gone in _reversedAt.Keys.Where(serial => ready.All(d => d.Serial != serial)).ToList())
                _reversedAt.Remove(gone);

            if (devices.Any(d => d.State == "unauthorized"))
                AdbStatusText = Tr.L("На телефоні з'явився запит — дозволь налагодження по USB для цього ПК.");
            else if (ready.Count == 0)
                AdbStatusText = devices.Count == 0
                    ? Tr.L("Телефон по USB не знайдено. Підключи кабель і ввімкни «Налагодження по USB».")
                    : Tr.L("Телефон знайдено, але він ще не готовий ({0}).", devices[0].State);
            else if (_reversedAt.Count > 0)
                AdbStatusText = Tr.L("USB готовий: {0}. На телефоні вибери режим USB.", string.Join(", ", ready.Select(d => d.Model ?? d.Serial)));
            else
                AdbStatusText = Tr.L("Не вдалося налаштувати переадресацію USB. Спробуй перепідключити кабель.");
        }
        catch (Exception ex)
        {
            AdbStatusText = Tr.L("Помилка ADB: {0}", ex.Message);
        }
        finally
        {
            _usbBusy = false;
        }
    }

    // ================================================================== firewall

    private bool _firewallBusy;
    private bool _firewallBlocked;
    public bool FirewallBlocked
    {
        get => _firewallBlocked;
        private set
        {
            if (Set(ref _firewallBlocked, value)) OnPropertyChanged(nameof(SetupNeeded));
        }
    }

    private LocText? _firewallText = Tr.L("Windows не пропускає з'єднання від телефона в цій мережі. Дозволь один раз.");
    public string FirewallText => _firewallText?.ToString() ?? "";

    /// <summary>Kept as the text's key, so it reads right after a language change.</summary>
    private LocText? FirewallTextText
    {
        set
        {
            _firewallText = value;
            OnPropertyChanged(nameof(FirewallText));
        }
    }

    private async Task CheckFirewall()
    {
        FirewallState state = await Firewall.CheckAsync(SystemIntegration.ExePath);
        // "Unknown" (no access to the firewall settings) is not worth nagging about.
        FirewallBlocked = state == FirewallState.Blocked;
    }

    private async Task FixFirewall()
    {
        if (_firewallBusy) return;
        _firewallBusy = true;
        CommandManager.InvalidateRequerySuggested();
        try
        {
            bool ok = await Firewall.AllowAsync(SystemIntegration.ExePath, Protocol.Port);
            if (ok)
            {
                FirewallBlocked = false;
                await CheckFirewall();
            }
            else
            {
                FirewallTextText = Tr.L("Дозвіл не надано. Натисни «Дозволити» й підтверди запит Windows.");
                FirewallBlocked = true;
            }
        }
        finally
        {
            _firewallBusy = false;
            CommandManager.InvalidateRequerySuggested();
        }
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

    private bool _animationsOff;
    /// <summary>"Вимкнути анімації": transitions, snow and the fireplace stand still.</summary>
    public bool AnimationsOff
    {
        get => _animationsOff;
        set
        {
            if (!Set(ref _animationsOff, value)) return;
            _s.AnimationsOff = value;
            Motion.UserOff = value;
            ScheduleSave();
        }
    }

    // ================================================================== theme

    private string _theme = ThemeManager.Default;
    private string? _pendingTheme;
    private bool _syncRemember;

    public IReadOnlyList<ThemeOption> ThemeOptions { get; private set; }
    public ICommand PickThemeCommand { get; }
    public ICommand SyncBothCommand { get; }
    public ICommand SyncLocalCommand { get; }
    public ICommand SyncCancelCommand { get; }

    public string ThemeName => Tr.T(ThemeManager.Get(_theme).Name);

    /// <summary>Theme changed while a phone is connected: 0 ask, 1 change on both, 2 only here.</summary>
    public int ThemeSyncIndex
    {
        get => _s.ThemeSync switch { "Both" => 1, "Local" => 2, _ => 0 };
        set
        {
            _s.ThemeSync = value switch { 1 => "Both", 2 => "Local", _ => "Ask" };
            ScheduleSave();
            OnPropertyChanged();
        }
    }

    public bool SyncDialogVisible => _pendingTheme != null || _pendingLanguage != null;

    public string SyncDialogTitle => _pendingLanguage != null ? Tr.T("Змінити мову й на телефоні?") : Tr.T("Змінити тему й на телефоні?");

    public string SyncDialogText
    {
        get
        {
            string phone = string.IsNullOrWhiteSpace(_phoneName) ? Tr.T("Телефон") : _phoneName;
            if (_pendingLanguage != null)
                return Tr.T("«{0}» зараз під'єднаний. Мову «{1}» можна поставити лише тут або одразу на обох.", phone, Translator.NameOf(_pendingLanguage));
            if (_pendingTheme != null)
                return Tr.T("«{0}» зараз під'єднаний. Тему «{1}» можна поставити лише тут або одразу на обох.", phone, Tr.T(ThemeManager.Get(_pendingTheme).Name));
            return "";
        }
    }

    // ------------------------------------------------------------------ language (3.0)

    private string? _pendingLanguage;

    /// <summary>The picker: "as in Windows" first, then each language in its own name.</summary>
    public IReadOnlyList<LanguageOption> LanguageOptions =>
        new[] { new LanguageOption(Translator.System, Translator.NameOf(Translator.System)) }
            .Concat(Translator.All.Select(l => new LanguageOption(l.Tag, l.Name)))
            .ToList();

    public string LanguageChoice
    {
        get => _s.Language;
        set => PickLanguage(value);
    }

    private void PickLanguage(string? choice)
    {
        choice ??= Translator.System;
        if (choice == _s.Language) return;
        bool phoneCanFollow = IsConnected && _connSecure;
        if (!phoneCanFollow || _s.ThemeSync == "Local") ApplyLanguage(choice, sendToPhone: false);
        else if (_s.ThemeSync == "Both") ApplyLanguage(choice, sendToPhone: true);
        else
        {
            SyncRemember = false;
            SetPendingLanguage(choice);
        }
    }

    private void SetPendingLanguage(string? choice)
    {
        _pendingLanguage = choice;
        OnPropertyChanged(nameof(SyncDialogVisible));
        OnPropertyChanged(nameof(SyncDialogTitle));
        OnPropertyChanged(nameof(SyncDialogText));
        OnPropertyChanged(nameof(LanguageChoice)); // the picker goes back until the question is answered
    }

    private void ApplyLanguage(string choice, bool sendToPhone)
    {
        _s.Language = choice;
        ScheduleSave();
        Translator.Instance.Apply(choice);
        OnPropertyChanged(nameof(LanguageChoice));
        if (sendToPhone && !_server.SendPref("lang", Translator.Instance.Current))
            Notify?.Invoke(Tr.T("Мову змінено лише на ПК: телефон зараз не на зв'язку."));
    }

    /// <summary>Every text follows the new language: the menu, the status lines, the help and all bindings.</summary>
    private void OnLanguageChanged()
    {
        string page = _page;
        NavItems = BuildNavItems();
        ThemeOptions = ThemeManager.All.Select(t => new ThemeOption(t) { IsSelected = t.Id == _theme }).ToList();
        _page = page;
        UpdateConnectionTexts();
        RaiseSummary();
        OnPropertyChanged(string.Empty);
    }

    /// <summary>For the self-test: the app in another language.</summary>
    internal void LanguageForTest(string language)
    {
        _s.Language = language;
        Translator.Instance.Apply(language);
    }

    public bool SyncRemember { get => _syncRemember; set => Set(ref _syncRemember, value); }

    private void PickTheme(string id)
    {
        if (!ThemeManager.All.Any(t => t.Id == id)) return;
        if (id == _theme) return;
        bool phoneCanFollow = IsConnected && _connSecure;
        if (!phoneCanFollow || _s.ThemeSync == "Local") ApplyTheme(id, sendToPhone: false);
        else if (_s.ThemeSync == "Both") ApplyTheme(id, sendToPhone: true);
        else
        {
            SyncRemember = false;
            SetPendingTheme(id);
        }
    }

    private void AnswerSync(bool both)
    {
        string? id = _pendingTheme;
        string? language = _pendingLanguage;
        SetPendingTheme(null);
        SetPendingLanguage(null);
        if (id == null && language == null) return;
        if (SyncRemember)
        {
            _s.ThemeSync = both ? "Both" : "Local";
            OnPropertyChanged(nameof(ThemeSyncIndex));
        }
        if (id != null) ApplyTheme(id, sendToPhone: both);
        if (language != null) ApplyLanguage(language, sendToPhone: both);
    }

    /// <summary>For the build's self-test: show the "both devices?" question without a phone.</summary>
    internal void AskSyncForTest(string id) => SetPendingTheme(id);

    /// <summary>For the self-test: what Start() would show, without opening ports or devices.</summary>
    internal void PrepareForTest()
    {
        BuildQr();
        LocalAddresses = "192.168.0.10";
        UpdateConnectionTexts();
    }

    /// <summary>For the self-test: a phone connects (or leaves) and talks at a fixed level.</summary>
    internal void ConnectForTest(bool on)
    {
        _phoneName = on ? "Pixel 8" : "";
        _connAddress = "192.168.0.23";
        IsConnected = on;
        Level = on ? 0.62 : 0;
        UpdateConnectionTexts();
    }

    internal void ResetWelcomeForTest()
    {
        _welcomeSkipped = false;
        RaiseSummary();
    }

    private void SetPendingTheme(string? id)
    {
        _pendingTheme = id;
        OnPropertyChanged(nameof(SyncDialogVisible));
        OnPropertyChanged(nameof(SyncDialogTitle));
        OnPropertyChanged(nameof(SyncDialogText));
    }

    private void ApplyTheme(string id, bool sendToPhone)
    {
        _theme = id;
        ThemeManager.Apply(id);
        _s.Theme = id;
        ScheduleSave();
        foreach (ThemeOption o in ThemeOptions) o.IsSelected = o.Id == id;
        OnPropertyChanged(nameof(ThemeName));
        if (sendToPhone && !_server.SendPref("theme", id))
            Notify?.Invoke(Tr.T("Тему змінено лише на ПК: телефон зараз не на зв'язку."));
    }

    /// <summary>The phone changed something with "на обох": do the same here, without asking again.</summary>
    private void OnPrefFromPhone(string key, string value)
    {
        if (key == "lang")
        {
            if (Translator.All.Any(l => l.Tag == value) && value != Translator.Instance.Current)
            {
                SetPendingLanguage(null);
                ApplyLanguage(value, sendToPhone: false);
            }
            return;
        }
        if (key != "theme" || !ThemeManager.All.Any(t => t.Id == value) || value == _theme) return;
        SetPendingTheme(null);
        ApplyTheme(value, sendToPhone: false);
    }

    // ================================================================== uninstall

    private bool _uninstalling;
    private UninstallPlan? _plan;
    private string? _cableSetup;

    public ICommand OpenUninstallCommand { get; }
    public ICommand ConfirmUninstallCommand { get; }
    public ICommand RetryUninstallCommand { get; }
    public ICommand SkipAdminUninstallCommand { get; }
    public ICommand CancelUninstallCommand { get; }
    public ICommand CloseAfterUninstallCommand { get; }

    /// <summary>Everything is removed; the window closes MicBridge for good.</summary>
    public event Action? UninstallFinished;

    /// <summary>"" (hidden), "confirm", "working", "declined" or "done".</summary>
    private string _uninstallStage = "";
    public string UninstallStage
    {
        get => _uninstallStage;
        private set
        {
            if (Set(ref _uninstallStage, value)) OnPropertyChanged(nameof(UninstallVisible));
        }
    }

    public bool UninstallVisible => _uninstallStage.Length > 0;

    private string _uninstallStatus = "";
    public string UninstallStatus { get => _uninstallStatus; private set => Set(ref _uninstallStatus, value); }

    private bool _uninstallCable = true;
    public bool UninstallCable { get => _uninstallCable; set => Set(ref _uninstallCable, value); }

    private bool _uninstallAdb = true;
    public bool UninstallAdb { get => _uninstallAdb; set => Set(ref _uninstallAdb, value); }

    private bool _uninstallSettings = true;
    public bool UninstallSettings { get => _uninstallSettings; set => Set(ref _uninstallSettings, value); }

    public bool ShowUninstallCable => !CableMissing;
    public bool ShowUninstallAdb => Uninstaller.HasOwnAdb;

    /// <summary>Opens the question; also used by "MicBridge.exe --uninstall" (Windows' app list).</summary>
    public void OpenUninstall()
    {
        if (_uninstalling) return;
        UninstallCable = !CableMissing;
        UninstallAdb = true;
        UninstallSettings = true;
        OnPropertyChanged(nameof(ShowUninstallCable));
        OnPropertyChanged(nameof(ShowUninstallAdb));
        UninstallStage = "confirm";
    }

    private void CancelUninstall()
    {
        if (!_uninstalling)
        {
            UninstallStage = "";
            return;
        }
        // Sound and connection are already stopped: start MicBridge afresh.
        AppSettings.Frozen = false;
        try
        {
            // "--restart" makes the new copy wait until this one has closed
            Process.Start(new ProcessStartInfo(SystemIntegration.ExePath, "--restart") { UseShellExecute = true });
        }
        catch (Exception)
        {
            // the user can start it again
        }
        UninstallFinished?.Invoke();
    }

    private async Task RunUninstall(bool retry)
    {
        if (!retry)
        {
            if (_uninstalling) return;
            _uninstalling = true;
            _plan = new UninstallPlan(UninstallCable && !CableMissing, UninstallAdb && Uninstaller.HasOwnAdb, UninstallSettings);
            AppSettings.Frozen = _plan.Settings; // nothing is written back into a folder being removed
            UninstallStage = "working";
            UninstallStatus = Tr.T("Вимикаю звук і з'єднання…");
            StopForUninstall();

            if (_plan.Cable)
            {
                _cableSetup = Uninstaller.FindInstalledCableSetup();
                if (_cableSetup == null)
                {
                    UninstallStatus = Tr.T("Завантажую програму видалення VB-Cable з vb-audio.com…");
                    try { _cableSetup = await Installers.DownloadVbCableAsync(); }
                    catch (Exception) { _cableSetup = null; }
                }
            }
        }
        UninstallStage = "working";

        bool needAdmin = _cableSetup != null || await Firewall.HasOwnRulesAsync(SystemIntegration.ExePath);
        if (needAdmin)
        {
            UninstallStatus = _cableSetup != null
                ? Tr.T("Видаляю VB-Cable і дозвіл у брандмауері. Підтверди запит Windows…")
                : Tr.T("Прибираю дозвіл у брандмауері. Підтверди запит Windows…");
            if (!await Uninstaller.RemoveSystemPartsAsync(_cableSetup))
            {
                UninstallStatus = _cableSetup != null
                    ? Tr.T("Windows не отримала згоди адміністратора, тому VB-Cable і дозвіл у брандмауері лишилися. Можна спробувати ще раз або видалити решту без цього.")
                    : Tr.T("Windows не отримала згоди адміністратора, тому дозвіл у брандмауері лишився. Можна спробувати ще раз або видалити решту без цього.");
                UninstallStage = "declined";
                return;
            }
        }
        await FinishUninstall(adminDone: true);
    }

    private async Task FinishUninstall(bool adminDone)
    {
        if (_plan == null) return;
        UninstallStage = "working";
        UninstallStatus = Tr.T("Прибираю файли…");
        UninstallPlan plan = _plan;
        await Task.Run(() => Uninstaller.RemoveUserParts(plan));

        var notes = new StringBuilder(Tr.T("Готово: MicBridge видалено з цього ПК."));
        if (plan.Cable)
        {
            bool cableLeft;
            try { cableLeft = AudioEngine.ListOutputs().Any(d => d.Name.Contains("CABLE Input", StringComparison.OrdinalIgnoreCase)); }
            catch (Exception) { cableLeft = false; }
            if (!adminDone || _cableSetup == null)
                notes.Append(Tr.T("\n\nVB-Cable лишився. Його можна видалити в Параметрах Windows → Програми."));
            else if (cableLeft)
                notes.Append(Tr.T("\n\nVB-Cable зникне після перезавантаження ПК."));
        }
        if (!Uninstaller.ScheduleFinalCleanup(plan))
            notes.Append(Tr.T("\n\nФайл програми лежить у папці, куди потрібні права адміністратора; видали його вручну: {0}", SystemIntegration.ExePath));
        notes.Append(Tr.T("\n\nНа телефоні MicBridge видаляється окремо: Налаштування → Видалити MicBridge."));
        UninstallStatus = notes.ToString();
        UninstallStage = "done";
    }

    /// <summary>Stops everything that holds files, ports or the audio driver, without saving.</summary>
    private void StopForUninstall()
    {
        _meterTimer.Stop();
        _usbTimer.Stop();
        _saveTimer.Stop();
        _deviceTimer.Stop();
        _updateTimer.Stop();
        try { _deviceWatcher?.Dispose(); } catch (Exception) { }
        try { _server.Dispose(); } catch (Exception) { }
        try { _audio.Dispose(); } catch (Exception) { }
    }

    /// <summary>For the self-test: show the question.</summary>
    internal void OpenUninstallForTest() => OpenUninstall();

    internal void CloseUninstallForTest() => UninstallStage = "";

    // ================================================================== navigation and summary

    private static Geometry Icon(string data)
    {
        Geometry g = Geometry.Parse(data);
        g.Freeze();
        return g;
    }

    public IReadOnlyList<NavItem> NavItems { get; private set; }

    private static NavItem[] BuildNavItems() => new[]
    {
        new NavItem("home", Tr.T("Головна"), Tr.T("стан телефона й звуку"), Icon("M3,11 L12,3 L21,11 M5,9.5 L5,21 L19,21 L19,9.5")),
        new NavItem("phones", Tr.T("Телефони"), Tr.T("сполучити й керувати"), Icon("M7,2 H17 A2,2 0 0 1 19,4 V20 A2,2 0 0 1 17,22 H7 A2,2 0 0 1 5,20 V4 A2,2 0 0 1 7,2 Z M11,18 H13")),
        new NavItem("sound", Tr.T("Звук"), Tr.T("обробка голосу"), Icon("M4,21 V14 M4,10 V3 M12,21 V12 M12,8 V3 M20,21 V16 M20,12 V3 M1,14 H7 M9,8 H15 M17,16 H23")),
        new NavItem("conn", Tr.T("Під'єднання"), Tr.T("Wi‑Fi і кабель"), Icon("M10,13 A5,5 0 0 0 17.5,13.5 L20.5,10.5 A5,5 0 0 0 13.5,3.5 L11.8,5.2 M14,11 A5,5 0 0 0 6.5,10.5 L3.5,13.5 A5,5 0 0 0 10.5,20.5 L12.2,18.8")),
        new NavItem("look", Tr.T("Вигляд"), Tr.T("теми й мова"), Icon("M12,22 A10,10 0 1 1 22,12 C22,14.8 19.8,16 17.5,16 H15 A2,2 0 0 0 13.5,19.3 A2,2 0 0 1 12,22 Z M7.5,10.5 L7.51,10.5 M12,7.5 L12.01,7.5 M16.5,10.5 L16.51,10.5")),
        new NavItem("app", Tr.T("Програма"), Tr.T("запуск і оновлення"), Icon("M3,5 H21 V19 H3 Z M3,9 H21")),
        new NavItem("help", Tr.T("Допомога"), Tr.T("відповіді на питання"), Icon("M12,2 A10,10 0 1 1 11.99,2 Z M9.1,9 A3,3 0 0 1 14.9,10 C14.9,12 11.9,13 11.9,13 M12,17 L12.01,17")),
    };
    public ICommand GoCommand { get; }
    public ICommand SkipWelcomeCommand { get; }

    private string _page = "home";
    public string Page
    {
        get => _page;
        set
        {
            if (!Set(ref _page, value)) return;
            OnPropertyChanged(nameof(PageTitle));
            OnPropertyChanged(nameof(SelectedNav));
        }
    }

    /// <summary>For the menu list; picking an item opens its page.</summary>
    public NavItem? SelectedNav
    {
        get => NavItems.FirstOrDefault(n => n.Id == _page);
        set
        {
            if (value != null) Page = value.Id;
        }
    }

    public string PageTitle => NavItems.FirstOrDefault(n => n.Id == _page)?.Label ?? Tr.T("Головна");

    private bool _welcomeSkipped;

    /// <summary>First run: no phone has ever been paired, so the home page explains how.</summary>
    public bool ShowWelcome => !_s.PairedOnce && !IsConnected && !_welcomeSkipped;
    public bool ShowDashboard => !ShowWelcome;

    private int _batteryLevel = -1;

    public string PhonePanelName => IsConnected ? StatusTitle : Tr.T("Телефон");

    public string PhonePanelSub
    {
        get
        {
            if (IsMuted) return Tr.T("Звук вимкнено");
            if (!IsConnected) return ShowWelcome ? Tr.T("Не сполучено · скануй QR") : Tr.T("Не під'єднано");
            if (PhoneInCall) return Tr.T("Дзвінок — пауза");
            string how = IsUsbConnection ? "USB" : "Wi‑Fi";
            return _batteryLevel >= 0 ? $"{how} · {_batteryLevel} %" : how;
        }
    }

    public string StatusPill => IsMuted ? Tr.T("Звук вимкнено")
        : !IsConnected ? Tr.T("Чекаю")
        : PhoneInCall ? Tr.T("Дзвінок на телефоні")
        : PhoneMuted ? Tr.T("Вимкнено на телефоні")
        : Tr.T("Тебе чути");

    private string _hudBattery = "--";
    public string HudBattery { get => _hudBattery; private set => Set(ref _hudBattery, value); }

    private string _hudBuffer = "--";
    public string HudBuffer { get => _hudBuffer; private set => Set(ref _hudBuffer, value); }

    private string _hudLoss = "--";
    public string HudLoss { get => _hudLoss; private set => Set(ref _hudLoss, value); }

    public string OutputDeviceName => SelectedDevice?.Name ?? Tr.T("Пристрій не вибрано");

    private void RaiseSummary()
    {
        OnPropertyChanged(nameof(ShowWelcome));
        OnPropertyChanged(nameof(ShowDashboard));
        OnPropertyChanged(nameof(PhonePanelName));
        OnPropertyChanged(nameof(PhonePanelSub));
        OnPropertyChanged(nameof(StatusPill));
    }

    /// <summary>Short answers, the same as on the phone, with the same phone screenshots.</summary>
    public IReadOnlyList<FaqItem> Faq => new[]
    {
        new FaqItem(Tr.T("Як під'єднати телефон уперше"), new[]
        {
            Tr.T("Відкрий MicBridge на ПК — на головній буде QR-код."),
            Tr.T("На телефоні натисни «Сканувати QR-код» і наведи камеру."),
            Tr.T("Готово: далі телефон знаходить ПК сам."),
        }),
        new FaqItem(Tr.T("Мене не чути в Discord, Zoom чи Telegram"), new[]
        {
            Tr.T("У програмі, де тебе не чути, відкрий налаштування голосу."),
            Tr.T("Вибери мікрофон «CABLE Output (VB-Audio Virtual Cable)»."),
            Tr.T("Або натисни в MicBridge → Звук «Зробити телефон мікрофоном Windows за замовчуванням»."),
        }),
        new FaqItem(Tr.T("Голос тихий або звучить як у робота"), new[]
        {
            Tr.T("У MicBridge → Звук натисни «Скинути налаштування звуку»."),
            Tr.T("У Discord вимкни його власне шумозаглушення — MicBridge уже прибирає шум."),
            Tr.T("Говори в навушниках, щоб телефон не чув динаміків."),
            Tr.T("Голос «здалеку» чи «під водою»: на ПК у «Звук» увімкни «Голос ближче» і зменш «Силу» шумозаглушення. Говори в нижній край телефона з 20–30 см."),
        }),
        new FaqItem(Tr.T("Як під'єднати по USB-кабелю"), new[]
        {
            Tr.T("Увімкни режим розробника: у «Про телефон» сім разів натисни «Номер збірки». На Motorola це «Ідентифікатори пристрою» → «Номер складання», на Xiaomi і POCO — «Версія ОС» («Версія системи»)."),
            Tr.T("У «Параметрах розробника» увімкни «Налагодження USB»."),
            Tr.T("Xiaomi покаже «Загроза» — це звичайне попередження про режим розробника. Постав галочку й натисни OK: MicBridge користується налагодженням лише для звуку по кабелю."),
            Tr.T("Під'єднай кабель. MicBridge на ПК сам завантажить ADB, якщо його ще немає."),
            Tr.T("Постав «Завжди дозволяти з цього комп'ютера» і натисни «Дозволити»."),
            Tr.T("У шторці з'явиться сповіщення про налагодження USB. Тепер натисни мікрофон."),
        },
            new[] { "usb_build|poco_build", "usb_debugging|poco_debugging", "poco_warning", null, "usb_allow", "usb_connected|poco_connected" },
            Intro: Tr.T("Найпростіше — майстер на телефоні: «Комп'ютери» → «USB-кабель». Він проведе тими самими кроками й сам відкриє потрібні екрани."),
            Note: Tr.T("Знімки з Motorola і POCO. На інших телефонах екрани трохи інші, але назви ті самі або схожі.")),
        new FaqItem(Tr.T("Велика затримка"), new[]
        {
            Tr.T("По кабелю затримка найменша."),
            Tr.T("У Wi‑Fi стань ближче до роутера або під'єднай ПК до роутера кабелем. Окремі загублені шматки звуку MicBridge відновлює сам («відновлено» на головній)."),
            Tr.T("У MicBridge → Звук можна зменшити буфер (якщо звук не переривається)."),
        }),
        new FaqItem(Tr.T("Телефон не бачить комп'ютер у Wi‑Fi"), new[]
        {
            Tr.T("Телефон і ПК мають бути в одній мережі (не гостьовій)."),
            Tr.T("У MicBridge → Під'єднання натисни «Дозволити в брандмауері»."),
            Tr.T("Або введи на телефоні адресу ПК вручну — вона є на сторінці «Під'єднання»."),
        }),
        new FaqItem(Tr.T("Немає спільного Wi‑Fi"), new[]
        {
            Tr.T("Найпростіше — кабель: по USB мережа не потрібна зовсім (див. «Як під'єднати по USB-кабелю»)."),
            Tr.T("ПК під'єднаний до роутера кабелем, а телефон у Wi‑Fi того самого роутера — це одна мережа, усе працює. Гостьова Wi‑Fi не підходить: вона відгороджує пристрої один від одного."),
            Tr.T("Роздача Wi‑Fi з телефона теж спрацює, але тоді весь інтернет ПК (Discord, Steam, ігри) піде через мобільний. Краще кабель."),
        }),
        new FaqItem(Tr.T("Як увімкнути мікрофон, не відкриваючи застосунок на телефоні"), new[]
        {
            Tr.T("На телефоні: Налаштування → «Плитка в шторці» → «Додати»."),
            Tr.T("Потягни шторку й натисни «MicBridge» — мікрофон увімкнеться для останнього ПК."),
            Tr.T("Ще один дотик вимикає; довге натискання відкриває застосунок."),
        },
            new[] { null, "tile", null },
            Note: Tr.T("Знімки з Motorola. На інших телефонах екрани трохи інші, але назви ті самі або схожі.")),
        new FaqItem(Tr.T("Що буде, якщо мені подзвонять"), new[]
        {
            Tr.T("Поки телефон дзвонить і поки триває розмова (звичайна чи в Telegram), MicBridge ставить мікрофон на паузу: на ПК тиша, мелодію й розмову там не чути."),
            Tr.T("ПК показує «Дзвінок на телефоні» і надсилає сповіщення."),
            Tr.T("Після дзвінка звук повертається сам, нічого натискати не треба."),
            Tr.T("Якщо телефон не помітив, що розмова скінчилась, натисни «Дзвінок закінчився» у сповіщенні MicBridge."),
            Tr.T("Хочеш, щоб після дзвінка мікрофон чекав, доки ти його увімкнеш? Вимкни «Після дзвінка вмикати звук сам» у налаштуваннях."),
        }),
        new FaqItem(Tr.T("Як змінити тему одразу на обох"), new[]
        {
            Tr.T("Під'єднай телефон і вибери тему на ПК або на телефоні."),
            Tr.T("MicBridge запитає «На обох?» — натисни «На обох»."),
            Tr.T("Галочка «Запам'ятати вибір» прибирає це питання; змінити вибір можна в «Вигляді»."),
        }),
        new FaqItem(Tr.T("Як вимкнути анімації"), new[]
        {
            Tr.T("На цьому ПК: «Вигляд» → внизу «Вимкнути анімації»."),
            Tr.T("Після цього програма не рухається зовсім — ні переходи, ні сніг, ні кольори фону."),
            Tr.T("На телефоні: Налаштування → Тема → внизу «Вимкнути анімації»."),
            Tr.T("MicBridge слухається й системного вимкнення анімацій — у Windows та в телефоні."),
        }, Last: true),
    };

    public AppSettings Settings => _s;

    public string VersionText => "MicBridge " + AppVersion.Display;

    // ================================================================== updates

    private enum UpdatePhase { None, Checking, UpToDate, Available, Downloading, Ready, Installing, Failed, Updated }

    private UpdatePhase _updatePhase;
    private Updater.Release? _release;
    private string? _updateFile;
    private string? _updateError;

    private bool _autoUpdate;
    public bool AutoUpdate
    {
        get => _autoUpdate;
        set
        {
            if (!Set(ref _autoUpdate, value)) return;
            _s.AutoUpdate = value;
            ScheduleSave();
            if (value && _updatePhase == UpdatePhase.None) _ = CheckUpdates(manual: false);
        }
    }

    public bool UpdateVisible => _updatePhase != UpdatePhase.None;
    public bool UpdateShowsProgress => _updatePhase is UpdatePhase.Downloading or UpdatePhase.Installing;
    public bool UpdateShowsButtons => _updatePhase is not (UpdatePhase.Checking or UpdatePhase.Downloading or UpdatePhase.Installing);

    public string UpdateTitle => _updatePhase switch
    {
        UpdatePhase.Checking => Tr.T("Шукаю оновлення…"),
        UpdatePhase.UpToDate => Tr.T("У тебе найновіша версія"),
        UpdatePhase.Available when _release!.IsMajor => Tr.T("Велике оновлення — {0}", _release.Display),
        UpdatePhase.Available => Tr.T("Оновлення {0}", _release!.Display),
        UpdatePhase.Downloading => Tr.T("Завантажую {0}…", _release!.Display),
        UpdatePhase.Ready => Tr.T("{0} готове до встановлення", _release!.Display),
        UpdatePhase.Installing => Tr.T("Встановлюю {0}…", _release!.Display),
        UpdatePhase.Failed => Tr.T("Оновлення не вдалося"),
        UpdatePhase.Updated => Tr.T("MicBridge оновлено — {0}", AppVersion.Display),
        _ => "",
    };

    public string? UpdateSubtitle => _updatePhase switch
    {
        UpdatePhase.UpToDate => VersionText,
        UpdatePhase.Ready => Tr.T("MicBridge перезапуститься за пару секунд, телефон підключиться сам. Або «Пізніше» — оновлення встановиться, коли вийдеш з програми."),
        UpdatePhase.Failed => _updateError,
        _ => null,
    };

    // the release notes as GitHub has them (Ukrainian, then "### English"); shown in the language of the moment
    private string? _updateNotes;

    public string? UpdateNotesText
    {
        get => PrettyNotes(_updateNotes);
        private set
        {
            _updateNotes = value;
            OnPropertyChanged();
        }
    }

    private double _updateProgress;
    public double UpdateProgress { get => _updateProgress; private set => Set(ref _updateProgress, value); }

    public string? UpdateActionText => _updatePhase switch
    {
        UpdatePhase.Available => Tr.T("Оновити"),
        UpdatePhase.Ready => Tr.T("Перезапустити й оновити"),
        UpdatePhase.Failed => Tr.T("Спробувати ще"),
        _ => null,
    };

    public string UpdateDismissText => UpdateActionText == null ? Tr.T("Добре") : Tr.T("Пізніше");

    /// <summary>The downloaded exe that should replace this one when MicBridge quits, if any.</summary>
    public string? PendingUpdateFile => _updatePhase == UpdatePhase.Installing || _uninstalling ? null : _updateFile;

    /// <summary>The new exe is in place: the window restarts MicBridge.</summary>
    public event Action? RestartRequested;

    public ICommand CheckUpdatesCommand { get; }
    public ICommand OpenLicenceCommand { get; }
    public ICommand UpdateActionCommand { get; }
    public ICommand UpdateLaterCommand { get; }

    private void SetUpdatePhase(UpdatePhase phase)
    {
        _updatePhase = phase;
        OnPropertyChanged(nameof(UpdateVisible));
        OnPropertyChanged(nameof(UpdateShowsProgress));
        OnPropertyChanged(nameof(UpdateShowsButtons));
        OnPropertyChanged(nameof(UpdateTitle));
        OnPropertyChanged(nameof(UpdateSubtitle));
        OnPropertyChanged(nameof(UpdateActionText));
        OnPropertyChanged(nameof(UpdateDismissText));
    }

    private static string? PrettyNotes(string? notes)
    {
        if (string.IsNullOrWhiteSpace(notes)) return null;
        string[] lines = notes.Replace("\r", "").Split('\n');
        int english = Array.FindIndex(lines, l => l.Trim().Equals("### English", StringComparison.OrdinalIgnoreCase));
        IEnumerable<string> part = english < 0 ? lines
            : Translator.Instance.Current == "uk" ? lines.Take(english)
            : lines.Skip(english + 1); // Spanish and Chinese get the English
        return string.Join("\n", part
                .Select(l => l.StartsWith("- ", StringComparison.Ordinal) ? "•  " + l[2..] : l)
                .Where(l => !l.StartsWith("#", StringComparison.Ordinal)))
            .Trim();
    }

    private async Task CheckUpdates(bool manual)
    {
        if (!Updater.Supported) return;
        if (_updatePhase is UpdatePhase.Checking or UpdatePhase.Downloading or UpdatePhase.Installing) return;
        if (_updateFile != null && !manual) return; // already downloaded, waiting for a restart
        if (manual) SetUpdatePhase(UpdatePhase.Checking);
        try
        {
            Updater.Release? release = await Updater.CheckAsync();
            if (release == null)
            {
                SetUpdatePhase(manual ? UpdatePhase.UpToDate : UpdatePhase.None);
                return;
            }
            if (_updateFile != null && _release?.Version == release.Version)
            {
                SetUpdatePhase(UpdatePhase.Ready);
                return;
            }
            _release = release;
            UpdateNotesText = release.Notes;
            bool postponed = !manual && _s.PostponedUpdate == release.Version;
            if (_autoUpdate || manual)
                await DownloadUpdate(quiet: postponed, notify: !manual);
            else
                SetUpdatePhase(postponed ? UpdatePhase.None : UpdatePhase.Available);
        }
        catch (Exception ex)
        {
            _updateError = Tr.T("Не вдалося перевірити: {0}", ex.Message);
            SetUpdatePhase(manual ? UpdatePhase.Failed : UpdatePhase.None);
        }
    }

    private async Task DownloadUpdate(bool quiet, bool notify = false)
    {
        if (_release == null) return;
        UpdateProgress = 0;
        if (!quiet) SetUpdatePhase(UpdatePhase.Downloading);
        try
        {
            _updateFile = await Updater.DownloadAsync(_release, new Progress<double>(p => UpdateProgress = p));
            _s.UpdateNotes = _updateNotes;
            ScheduleSave();
            SetUpdatePhase(quiet ? UpdatePhase.None : UpdatePhase.Ready);
            if (!quiet && notify) Notify?.Invoke(Tr.T("Оновлення {0} готове. Відкрий MicBridge, щоб встановити.", _release.Display));
        }
        catch (Exception ex)
        {
            _updateFile = null;
            _updateError = Tr.T("Не вдалося завантажити: {0}", ex.Message);
            SetUpdatePhase(quiet ? UpdatePhase.None : UpdatePhase.Failed);
        }
    }

    private async Task UpdateAction()
    {
        switch (_updatePhase)
        {
            case UpdatePhase.Available:
                await DownloadUpdate(quiet: false);
                break;
            case UpdatePhase.Ready when _updateFile != null:
                SetUpdatePhase(UpdatePhase.Installing);
                UpdateProgress = 1;
                bool ok;
                try
                {
                    ok = await Updater.InstallAsync(_updateFile, mayElevate: true);
                }
                catch (Exception ex)
                {
                    _updateError = Tr.T("Не вдалося замінити програму: {0}", ex.Message);
                    SetUpdatePhase(UpdatePhase.Failed);
                    return;
                }
                if (!ok)
                {
                    _updateError = Tr.T("Windows не дозволила замінити файл програми. Спробуй ще раз або завантаж нову версію з GitHub.");
                    SetUpdatePhase(UpdatePhase.Failed);
                    return;
                }
                _updateFile = null;
                RestartRequested?.Invoke();
                break;
            case UpdatePhase.Failed:
                if (_release != null && _updateFile == null) await DownloadUpdate(quiet: false);
                else if (_release != null && _updateFile != null) SetUpdatePhase(UpdatePhase.Ready);
                else await CheckUpdates(manual: true);
                break;
        }
    }

    private void UpdateLater()
    {
        if (_release != null && _updatePhase is UpdatePhase.Available or UpdatePhase.Ready or UpdatePhase.Failed)
        {
            _s.PostponedUpdate = _release.Version;
            ScheduleSave();
        }
        SetUpdatePhase(UpdatePhase.None);
    }

    // ================================================================== commands

    public ICommand ToggleMuteCommand { get; }
    public ICommand RefreshDevicesCommand { get; }
    public ICommand InstallCableCommand { get; }
    public ICommand MakeDefaultMicCommand { get; }
    public ICommand OpenSoundSettingsCommand { get; }
    public ICommand FixFirewallCommand { get; }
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
        _updateTimer.Stop();
        _deviceWatcher?.Dispose();
        _s.Save();
        _server.Dispose();
        _audio.Dispose();
    }
}
