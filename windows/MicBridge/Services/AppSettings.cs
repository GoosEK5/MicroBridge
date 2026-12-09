using System;
using System.IO;
using System.Text.Json;

namespace MicBridge.Services;

public sealed class AppSettings
{
    public string? OutputDeviceId { get; set; }
    public double GainDb { get; set; }
    public bool HighPass { get; set; } = true;
    public bool Gate { get; set; }
    public double GateThresholdDb { get; set; } = -45;
    public double BufferMs { get; set; } = 40;
    public bool Monitor { get; set; }
    public bool AutoUsb { get; set; } = true;
    public string? AdbPath { get; set; }
    public bool CloseToTray { get; set; } = true;
    /// <summary>A Windows notification (and sound) when the phone vanishes or a call starts on it.</summary>
    public bool WarnWhenMicLost { get; set; } = true;
    public bool StartMinimized { get; set; }
    public bool TrayHintShown { get; set; }
    /// <summary>The app's own "no animations" (Look page): everything stands still, as with Windows' setting off.</summary>
    public bool AnimationsOff { get; set; }
    /// <summary>Theme id, shared with the phone (dark, light, xmas, summer, indigo, glass, aero, amber, olive, navy, pixel).</summary>
    public string Theme { get; set; } = "dark";
    /// <summary>Language: uk, en, es, zh, or "system" (the Windows display language).</summary>
    public string Language { get; set; } = "system";
    /// <summary>Theme or language changed while a phone is connected: "Ask", "Both" or "Local".</summary>
    public string ThemeSync { get; set; } = "Ask";
    public double? WindowLeft { get; set; }
    public double? WindowTop { get; set; }
    public double? WindowWidth { get; set; }
    public double? WindowHeight { get; set; }
    public bool WindowMaximized { get; set; }
    /// <summary>2 from version 2.0 (side menu); older windows are widened once.</summary>
    public int LayoutVersion { get; set; }
    public string? PairingCode { get; set; }
    public bool RequirePairing { get; set; } = true;
    public bool PairedOnce { get; set; }
    public bool NoiseSuppression { get; set; } = true;
    /// <summary>Per cent of RNNoise's result in the mix (4.0); the rest is the untouched voice.</summary>
    public double DenoiseStrength { get; set; } = 90;
    /// <summary>"Голос ближче" (4.0): EQ, leveller and compressor.</summary>
    public bool VoiceCloser { get; set; } = true;
    public bool AutoUpdate { get; set; } = true;
    /// <summary>A version the user hid with "Пізніше"; its card is not shown again by itself.</summary>
    public string? PostponedUpdate { get; set; }
    /// <summary>The version that ran last time, to say "оновлено" once after an update.</summary>
    public string? LastVersion { get; set; }
    /// <summary>What's new in the update being installed, shown after the restart.</summary>
    public string? UpdateNotes { get; set; }

    /// <summary>Set while MicBridge is being removed: nothing is written back.</summary>
    public static bool Frozen { get; set; }

    public static string FilePath =>
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ApplicationData), "MicBridge", "settings.json");

    public static AppSettings Load()
    {
        try
        {
            if (File.Exists(FilePath))
                return JsonSerializer.Deserialize<AppSettings>(File.ReadAllText(FilePath)) ?? new AppSettings();
        }
        catch (Exception)
        {
            // broken file: start with defaults
        }
        return new AppSettings();
    }

    public void Save()
    {
        if (Frozen) return;
        try
        {
            Directory.CreateDirectory(Path.GetDirectoryName(FilePath)!);
            File.WriteAllText(FilePath, JsonSerializer.Serialize(this, new JsonSerializerOptions { WriteIndented = true }));
        }
        catch (Exception)
        {
            // not critical
        }
    }
}
