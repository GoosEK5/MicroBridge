using System;
using System.Text;
using System.Threading.Tasks;

namespace MicBridge.Services;

public enum FirewallState { Ok, Blocked, Unknown }

/// <summary>
/// Checks whether Windows Firewall lets phones reach MicBridge on the current network
/// (private or public), and fixes it with one administrator prompt.
/// </summary>
public static class Firewall
{
    private const int Inbound = 1;
    private const int ActionBlock = 0;
    private const int ProtocolUdp = 17;
    private const int ProtocolAny = 256;

    public static Task<FirewallState> CheckAsync(string exePath) => Task.Run(() => Check(exePath));

    private static FirewallState Check(string exePath)
    {
        try
        {
            Type? type = Type.GetTypeFromProgID("HNetCfg.FwPolicy2");
            if (type == null) return FirewallState.Unknown;
            dynamic policy = Activator.CreateInstance(type)!;
            int profiles = (int)policy.CurrentProfileTypes;

            bool allowed = false;
            foreach (dynamic rule in policy.Rules)
            {
                string? app = rule.ApplicationName;
                if (app == null || !string.Equals(app, exePath, StringComparison.OrdinalIgnoreCase)) continue;
                if (!(bool)rule.Enabled || (int)rule.Direction != Inbound) continue;
                if (((int)rule.Profiles & profiles) == 0) continue;
                int protocol = (int)rule.Protocol;
                if (protocol != ProtocolUdp && protocol != ProtocolAny) continue;
                // A "Cancel" on Windows' own prompt leaves block rules, and a block always wins.
                if ((int)rule.Action == ActionBlock) return FirewallState.Blocked;
                allowed = true;
            }
            return allowed ? FirewallState.Ok : FirewallState.Blocked;
        }
        catch (Exception)
        {
            return FirewallState.Unknown;
        }
    }

    /// <summary>Whether any firewall rule belongs to MicBridge (by name or by program). Needs no admin rights.</summary>
    public static Task<bool> HasOwnRulesAsync(string exePath) => Task.Run(() =>
    {
        try
        {
            Type? type = Type.GetTypeFromProgID("HNetCfg.FwPolicy2");
            if (type == null) return true; // cannot tell: try to remove
            dynamic policy = Activator.CreateInstance(type)!;
            foreach (dynamic rule in policy.Rules)
            {
                string? app = rule.ApplicationName;
                string? name = rule.Name;
                if (string.Equals(name, "MicBridge", StringComparison.OrdinalIgnoreCase)) return true;
                if (app != null && string.Equals(app, exePath, StringComparison.OrdinalIgnoreCase)) return true;
            }
            return false;
        }
        catch (Exception)
        {
            return true;
        }
    });

    /// <summary>Removes MicBridge's old (blocking) rules and allows its UDP port on every network type.</summary>
    public static async Task<bool> AllowAsync(string exePath, int port)
    {
        string p = exePath.Replace("'", "''");
        string script =
            "$p = '" + p + "'\n" +
            "Get-NetFirewallApplicationFilter -Program $p -ErrorAction SilentlyContinue | " +
            "Get-NetFirewallRule -ErrorAction SilentlyContinue | Remove-NetFirewallRule -ErrorAction SilentlyContinue\n" +
            "try {\n" +
            "  New-NetFirewallRule -DisplayName 'MicBridge' -Direction Inbound -Action Allow -Program $p " +
            "-Protocol UDP -LocalPort " + port + " -Profile Any -ErrorAction Stop | Out-Null\n" +
            "  exit 0\n" +
            "} catch { exit 1 }\n";
        string encoded = Convert.ToBase64String(Encoding.Unicode.GetBytes(script));
        int? code = await Installers.RunElevatedAsync(
            "powershell.exe",
            "-NoProfile -ExecutionPolicy Bypass -WindowStyle Hidden -EncodedCommand " + encoded,
            hidden: true);
        return code == 0;
    }
}
