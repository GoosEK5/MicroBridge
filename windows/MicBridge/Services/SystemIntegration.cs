using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Diagnostics;
using System.Net.NetworkInformation;
using System.Net.Sockets;
using System.Threading.Tasks;
using Microsoft.Win32;
using MicBridge.Net;

namespace MicBridge.Services;

public static class SystemIntegration
{
    private const string RunKey = @"Software\Microsoft\Windows\CurrentVersion\Run";
    private const string AppName = "MicBridge";

    public static string ExePath => Environment.ProcessPath ?? "MicBridge.exe";

    public static bool IsAutostartEnabled()
    {
        using RegistryKey? key = Registry.CurrentUser.OpenSubKey(RunKey);
        return key?.GetValue(AppName) is string;
    }

    public static void SetAutostart(bool enabled)
    {
        using RegistryKey? key = Registry.CurrentUser.OpenSubKey(RunKey, writable: true)
                                 ?? Registry.CurrentUser.CreateSubKey(RunKey);
        if (enabled) key.SetValue(AppName, $"\"{ExePath}\" --minimized");
        else key.DeleteValue(AppName, throwOnMissingValue: false);
    }

    public static void OpenUrl(string url)
    {
        try { Process.Start(new ProcessStartInfo(url) { UseShellExecute = true }); }
        catch (Exception) { }
    }

    /// <summary>Opens the classic Sound dialog on the Recording tab.</summary>
    public static void OpenRecordingDevices()
    {
        try { Process.Start(new ProcessStartInfo("control.exe", "mmsys.cpl,,1") { UseShellExecute = true }); }
        catch (Exception) { }
    }

    /// <summary>
    /// Allows incoming UDP on our port so phones can find and reach this PC.
    /// Asks for administrator rights (UAC). Returns false if the user declined.
    /// </summary>
    public static async Task<bool> AddFirewallRuleAsync()
    {
        string args = $"advfirewall firewall add rule name=\"{AppName}\" dir=in action=allow protocol=UDP " +
                      $"localport={Protocol.Port} program=\"{ExePath}\" profile=any";
        try
        {
            using var p = Process.Start(new ProcessStartInfo("netsh.exe", args)
            {
                UseShellExecute = true,
                Verb = "runas",
                WindowStyle = ProcessWindowStyle.Hidden,
            });
            if (p == null) return false;
            await p.WaitForExitAsync();
            return p.ExitCode == 0;
        }
        catch (Win32Exception)
        {
            return false; // UAC cancelled
        }
    }

    public static List<string> GetLocalIPv4()
    {
        var result = new List<string>();
        try
        {
            foreach (NetworkInterface ni in NetworkInterface.GetAllNetworkInterfaces())
            {
                if (ni.OperationalStatus != OperationalStatus.Up) continue;
                if (ni.NetworkInterfaceType is NetworkInterfaceType.Loopback or NetworkInterfaceType.Tunnel) continue;
                string desc = ni.Description.ToLowerInvariant();
                if (desc.Contains("virtual") || desc.Contains("vmware") || desc.Contains("hyper-v")) continue;
                foreach (UnicastIPAddressInformation a in ni.GetIPProperties().UnicastAddresses)
                {
                    if (a.Address.AddressFamily == AddressFamily.InterNetwork)
                        result.Add(a.Address.ToString());
                }
            }
        }
        catch (Exception) { }
        return result;
    }
}
