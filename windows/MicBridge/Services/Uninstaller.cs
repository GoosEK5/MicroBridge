using System;
using System.Diagnostics;
using System.IO;
using System.Linq;
using System.Text;
using System.Threading.Tasks;
using Microsoft.Win32;

namespace MicBridge.Services;

/// <summary>What to remove besides MicBridge itself.</summary>
public sealed record UninstallPlan(bool Cable, bool Adb, bool Settings);

/// <summary>
/// Removes MicBridge from this PC together with everything it set up or downloaded:
/// the VB-Cable driver, ADB, the firewall rules, autostart, the entry in Windows' app list,
/// settings, temporary files and finally MicBridge.exe itself.
/// </summary>
public static class Uninstaller
{
    private const string AppName = "MicBridge";
    private const string UninstallKey = @"Software\Microsoft\Windows\CurrentVersion\Uninstall\MicBridge";
    private const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";

    public static string ExePath => SystemIntegration.ExePath;
    /// <summary>%APPDATA%\MicBridge: settings and the pairing key.</summary>
    public static string SettingsDir => Path.GetDirectoryName(AppSettings.FilePath)!;
    /// <summary>%LOCALAPPDATA%\MicBridge: ADB, downloaded updates, the noise-suppression library.</summary>
    public static string LocalDir => Installers.AdbRoot;
    public static string TempDir => Path.Combine(Path.GetTempPath(), AppName);
    public static string OwnAdb => Path.Combine(LocalDir, "platform-tools", "adb.exe");
    public static bool HasOwnAdb => File.Exists(OwnAdb);

    // ------------------------------------------------------------------ app list entry

    /// <summary>
    /// Lists MicBridge in Windows' installed apps (for this user, no administrator rights needed),
    /// so it can also be removed from Settings → Apps. Called on every start, so a moved exe is followed.
    /// </summary>
    public static void Register()
    {
        try
        {
            using RegistryKey key = Registry.CurrentUser.CreateSubKey(UninstallKey);
            string exe = ExePath;
            key.SetValue("DisplayName", AppName);
            key.SetValue("DisplayVersion", AppVersion.Number);
            key.SetValue("Publisher", "GoosEK5");
            key.SetValue("DisplayIcon", exe + ",0");
            key.SetValue("InstallLocation", Path.GetDirectoryName(exe) ?? "");
            key.SetValue("UninstallString", $"\"{exe}\" --uninstall");
            key.SetValue("URLInfoAbout", "https://github.com/GoosEK5/MicroBridge");
            key.SetValue("Comments", Tr.T("Телефон як мікрофон для ПК.") + " " + "Створено з допомогою Claude (Anthropic).");
            key.SetValue("NoModify", 1, RegistryValueKind.DWord);
            key.SetValue("NoRepair", 1, RegistryValueKind.DWord);
            long kb = File.Exists(exe) ? new FileInfo(exe).Length / 1024 : 0;
            key.SetValue("EstimatedSize", (int)Math.Min(kb, int.MaxValue), RegistryValueKind.DWord);
        }
        catch (Exception)
        {
            // only a convenience
        }
    }

    // ------------------------------------------------------------------ parts that need administrator rights

    /// <summary>VB-Cable keeps its own setup program in Program Files; it also removes the driver.</summary>
    public static string? FindInstalledCableSetup()
    {
        foreach (Environment.SpecialFolder root in new[] { Environment.SpecialFolder.ProgramFiles, Environment.SpecialFolder.ProgramFilesX86 })
        {
            try
            {
                string dir = Path.Combine(Environment.GetFolderPath(root), "VB", "CABLE");
                if (!Directory.Exists(dir)) continue;
                string[] setups = Directory.GetFiles(dir, "VBCABLE_Setup*.exe");
                string? pick = setups.FirstOrDefault(f => Path.GetFileName(f).Equals("VBCABLE_Setup_x64.exe", StringComparison.OrdinalIgnoreCase))
                               ?? setups.FirstOrDefault();
                if (pick != null) return pick;
            }
            catch (Exception)
            {
                // look further
            }
        }
        return null;
    }

    /// <summary>
    /// Removes the VB-Cable driver (when a setup program is given) and MicBridge's firewall rules,
    /// with a single administrator prompt. Returns false if the prompt was declined.
    /// </summary>
    public static async Task<bool> RemoveSystemPartsAsync(string? cableSetup)
    {
        string exe = ExePath.Replace("'", "''");
        var script = new StringBuilder();
        script.AppendLine("$ErrorActionPreference = 'SilentlyContinue'");
        if (cableSetup != null)
        {
            string setup = cableSetup.Replace("'", "''");
            script.AppendLine($"Start-Process -FilePath '{setup}' -ArgumentList '-u','-h' -Wait");
        }
        script.AppendLine("Get-NetFirewallRule -DisplayName 'MicBridge' | Remove-NetFirewallRule");
        script.AppendLine($"Get-NetFirewallApplicationFilter -Program '{exe}' | Get-NetFirewallRule | Remove-NetFirewallRule");
        script.AppendLine("netsh advfirewall firewall delete rule name=MicBridge | Out-Null");
        script.AppendLine("exit 0");
        string encoded = Convert.ToBase64String(Encoding.Unicode.GetBytes(script.ToString()));
        int? code = await Installers.RunElevatedAsync(
            "powershell.exe",
            "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -EncodedCommand " + encoded,
            hidden: true);
        return code != null;
    }

    // ------------------------------------------------------------------ this user's parts

    /// <summary>Autostart, the app list entry, ADB, downloads and (if chosen) the settings. Never throws.</summary>
    public static void RemoveUserParts(UninstallPlan plan)
    {
        if (plan.Adb) StopOwnAdb();
        Try(() =>
        {
            using RegistryKey? run = Registry.CurrentUser.OpenSubKey(RunKey, writable: true);
            run?.DeleteValue(AppName, throwOnMissingValue: false);
        });
        Try(() => Registry.CurrentUser.DeleteSubKeyTree(UninstallKey, throwOnMissingSubKey: false));
        DeleteDir(TempDir);
        DeleteDir(Path.Combine(LocalDir, "update"));
        if (plan.Adb) DeleteDir(Path.Combine(LocalDir, "platform-tools"));
        if (plan.Settings) DeleteDir(SettingsDir);
    }

    /// <summary>The ADB server MicBridge started keeps adb.exe busy; stop it so the files can go.</summary>
    private static void StopOwnAdb()
    {
        if (!HasOwnAdb) return;
        Try(() =>
        {
            using Process? p = Process.Start(new ProcessStartInfo(OwnAdb, "kill-server")
            {
                UseShellExecute = false,
                CreateNoWindow = true,
            });
            p?.WaitForExit(5000);
        });
        foreach (Process p in Process.GetProcessesByName("adb"))
        {
            Try(() =>
            {
                string? path = p.MainModule?.FileName;
                if (path != null && path.Equals(OwnAdb, StringComparison.OrdinalIgnoreCase))
                {
                    p.Kill();
                    p.WaitForExit(3000);
                }
            });
            p.Dispose();
        }
    }

    /// <summary>
    /// After MicBridge has closed, a hidden helper deletes MicBridge.exe and the folders still in use.
    /// Returns false if the exe sits where this user cannot delete it (then the user is told where it is).
    /// </summary>
    public static bool ScheduleFinalCleanup(UninstallPlan plan)
    {
        string exe = ExePath;
        string dir = Path.GetDirectoryName(exe) ?? "";
        bool removable = CanWrite(dir);

        static string Q(string s) => "'" + s.Replace("'", "''") + "'";
        var script = new StringBuilder();
        script.AppendLine("$ErrorActionPreference = 'SilentlyContinue'");
        script.AppendLine($"Wait-Process -Id {Environment.ProcessId}");
        script.AppendLine("Start-Sleep -Milliseconds 700");
        if (removable)
        {
            script.AppendLine($"Remove-Item -LiteralPath {Q(exe)} -Force");
            script.AppendLine($"Remove-Item -LiteralPath {Q(exe + ".old")} -Force");
            // the folder goes too if MicBridge was the only thing in it
            if (Path.GetFileName(dir).Contains(AppName, StringComparison.OrdinalIgnoreCase))
            {
                foreach (string extra in new[] { "THIRD-PARTY-NOTICES.md", "RNNOISE-LICENSE.txt" })
                    script.AppendLine($"Remove-Item -LiteralPath {Q(Path.Combine(dir, extra))} -Force");
                script.AppendLine($"if (-not (Get-ChildItem -LiteralPath {Q(dir)} -Force)) {{ Remove-Item -LiteralPath {Q(dir)} -Force }}");
            }
        }
        script.AppendLine($"Remove-Item -LiteralPath {Q(Path.Combine(LocalDir, "native"))} -Recurse -Force");
        script.AppendLine($"Remove-Item -LiteralPath {Q(Path.Combine(LocalDir, "update"))} -Recurse -Force");
        if (plan.Adb) script.AppendLine($"Remove-Item -LiteralPath {Q(Path.Combine(LocalDir, "platform-tools"))} -Recurse -Force");
        script.AppendLine($"if (-not (Get-ChildItem -LiteralPath {Q(LocalDir)} -Force)) {{ Remove-Item -LiteralPath {Q(LocalDir)} -Force }}");
        if (plan.Settings) script.AppendLine($"Remove-Item -LiteralPath {Q(SettingsDir)} -Recurse -Force");
        script.AppendLine($"Remove-Item -LiteralPath {Q(TempDir)} -Recurse -Force");

        string encoded = Convert.ToBase64String(Encoding.Unicode.GetBytes(script.ToString()));
        Try(() =>
        {
            Process.Start(new ProcessStartInfo("powershell.exe",
                "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -EncodedCommand " + encoded)
            {
                UseShellExecute = false,
                CreateNoWindow = true,
                WorkingDirectory = Path.GetTempPath(), // not the folder being deleted
            })?.Dispose();
        });
        return removable;
    }

    private static bool CanWrite(string dir)
    {
        try
        {
            string probe = Path.Combine(dir, ".micbridge-uninstall-" + Guid.NewGuid().ToString("N"));
            File.WriteAllText(probe, "");
            File.Delete(probe);
            return true;
        }
        catch (Exception)
        {
            return false;
        }
    }

    private static void DeleteDir(string path) => Try(() =>
    {
        if (Directory.Exists(path)) Directory.Delete(path, recursive: true);
    });

    private static void Try(Action action)
    {
        try { action(); }
        catch (Exception) { /* the final helper or the user can finish it */ }
    }
}
