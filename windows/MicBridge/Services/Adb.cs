using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Text;
using System.Threading;
using System.Threading.Tasks;

namespace MicBridge.Services;

public sealed record AdbDevice(string Serial, string State, string? Model);

/// <summary>
/// Runs Google's adb.exe to forward the phone's localhost:47820 to this PC (adb reverse),
/// which is how the USB connection works. adb itself is not bundled: see README.
/// </summary>
public static class Adb
{
    private static bool _serverStarted;

    public static string? Find(string? customPath)
    {
        var candidates = new List<string>();
        if (!string.IsNullOrWhiteSpace(customPath)) candidates.Add(customPath);
        string baseDir = AppContext.BaseDirectory;
        candidates.Add(Path.Combine(baseDir, "adb.exe"));
        candidates.Add(Path.Combine(baseDir, "platform-tools", "adb.exe"));
        candidates.Add(Path.Combine(Installers.AdbRoot, "platform-tools", "adb.exe"));
        string local = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
        candidates.Add(Path.Combine(local, "Android", "Sdk", "platform-tools", "adb.exe"));
        string? path = Environment.GetEnvironmentVariable("PATH");
        if (path != null)
        {
            foreach (string dir in path.Split(Path.PathSeparator, StringSplitOptions.RemoveEmptyEntries))
            {
                try { candidates.Add(Path.Combine(dir.Trim().Trim('"'), "adb.exe")); }
                catch (ArgumentException) { /* bad PATH entry */ }
            }
        }
        foreach (string c in candidates)
        {
            try { if (File.Exists(c)) return c; }
            catch (Exception) { }
        }
        return null;
    }

    public static async Task<List<AdbDevice>> GetDevicesAsync(string adb)
    {
        await EnsureServerAsync(adb);
        var (_, output) = await RunAsync(adb, "devices -l");
        var list = new List<AdbDevice>();
        foreach (string raw in output.Split('\n'))
        {
            string line = raw.Trim();
            if (line.Length == 0 || line.StartsWith("List of devices") || line.StartsWith("*")) continue;
            string[] parts = line.Split((char[]?)null, StringSplitOptions.RemoveEmptyEntries);
            if (parts.Length < 2) continue;
            string? model = null;
            foreach (string p in parts)
            {
                if (p.StartsWith("model:")) model = p.Substring(6).Replace('_', ' ');
            }
            list.Add(new AdbDevice(parts[0], parts[1], model));
        }
        return list;
    }

    /// <summary>True if the phone already forwards this port to the PC (it is lost when adb or the phone restarts).</summary>
    public static async Task<bool> HasReverseAsync(string adb, string serial, int port)
    {
        var (code, output) = await RunAsync(adb, $"-s {serial} reverse --list");
        return code == 0 && output.Contains($"tcp:{port} tcp:{port}", StringComparison.Ordinal);
    }

    public static async Task<bool> ReverseAsync(string adb, string serial, int port)
    {
        var (code, _) = await RunAsync(adb, $"-s {serial} reverse tcp:{port} tcp:{port}");
        return code == 0;
    }

    /// <summary>
    /// Starts the adb daemon without redirected output. If a redirected command started it,
    /// the daemon would inherit our pipes and reading the output would never finish.
    /// </summary>
    private static async Task EnsureServerAsync(string adb)
    {
        if (_serverStarted) return;
        var psi = new ProcessStartInfo(adb, "start-server") { UseShellExecute = false, CreateNoWindow = true };
        using var p = Process.Start(psi);
        if (p != null)
        {
            using var cts = new CancellationTokenSource(15000);
            try { await p.WaitForExitAsync(cts.Token); }
            catch (OperationCanceledException) { }
        }
        _serverStarted = true;
    }

    private static async Task<(int Code, string Output)> RunAsync(string adb, string args, int timeoutMs = 8000)
    {
        var psi = new ProcessStartInfo(adb, args)
        {
            UseShellExecute = false,
            CreateNoWindow = true,
            RedirectStandardOutput = true,
            RedirectStandardError = true,
            StandardOutputEncoding = Encoding.UTF8,
            StandardErrorEncoding = Encoding.UTF8,
        };
        using var p = Process.Start(psi) ?? throw new InvalidOperationException(Tr.T("adb не запустився"));
        Task<string> outTask = p.StandardOutput.ReadToEndAsync();
        Task<string> errTask = p.StandardError.ReadToEndAsync();
        using (var cts = new CancellationTokenSource(timeoutMs))
        {
            try
            {
                await p.WaitForExitAsync(cts.Token);
            }
            catch (OperationCanceledException)
            {
                try { p.Kill(true); } catch (Exception) { }
                throw new TimeoutException(Tr.T("adb не відповідає"));
            }
        }
        await Task.WhenAny(Task.WhenAll(outTask, errTask), Task.Delay(1000));
        string output = (outTask.IsCompletedSuccessfully ? outTask.Result : "") +
                        (errTask.IsCompletedSuccessfully ? errTask.Result : "");
        return (p.ExitCode, output);
    }
}
