using System;
using System.Collections.Generic;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Linq;
using System.Net.Http;
using System.Runtime.InteropServices;
using System.Text.RegularExpressions;
using System.Threading.Tasks;

namespace MicBridge.Services;

/// <summary>
/// Downloads the two helpers MicBridge relies on from their official sites, at the user's request:
/// VB-Cable (virtual microphone driver, vb-audio.com) and ADB (USB link, Google).
/// </summary>
public static class Installers
{
    private static readonly HttpClient Http = CreateHttp();

    public static string AdbRoot =>
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "MicBridge");

    private static string TempRoot => Path.Combine(Path.GetTempPath(), "MicBridge");

    private static HttpClient CreateHttp()
    {
        var http = new HttpClient { Timeout = TimeSpan.FromMinutes(3) };
        http.DefaultRequestHeaders.UserAgent.ParseAdd("MicBridge/" + AppVersion.Number + " (Windows)");
        return http;
    }

    /// <summary>Downloads and unpacks the newest VB-Cable package; returns the setup program for this PC.</summary>
    public static async Task<string> DownloadVbCableAsync()
    {
        Directory.CreateDirectory(TempRoot);
        string zip = Path.Combine(TempRoot, "vbcable.zip");
        string dir = Path.Combine(TempRoot, "vbcable");

        Exception? last = null;
        foreach (string url in await VbCableUrlsAsync())
        {
            try
            {
                await DownloadAsync(url, zip);
                last = null;
                break;
            }
            catch (Exception ex)
            {
                last = ex;
            }
        }
        if (last != null) throw last;

        if (Directory.Exists(dir)) Directory.Delete(dir, recursive: true);
        ZipFile.ExtractToDirectory(zip, dir);

        string[] setups = Directory.GetFiles(dir, "VBCABLE_Setup*.exe", SearchOption.AllDirectories);
        bool arm = RuntimeInformation.OSArchitecture == Architecture.Arm64;
        string? pick =
            (arm ? setups.FirstOrDefault(f => Path.GetFileName(f).Contains("arm64", StringComparison.OrdinalIgnoreCase)) : null)
            ?? setups.FirstOrDefault(f => Path.GetFileName(f).Equals("VBCABLE_Setup_x64.exe", StringComparison.OrdinalIgnoreCase))
            ?? setups.FirstOrDefault(f => Path.GetFileName(f).Contains("x64", StringComparison.OrdinalIgnoreCase))
            ?? setups.FirstOrDefault();
        return pick ?? throw new FileNotFoundException(Tr.T("в архіві немає програми встановлення"));
    }

    /// <summary>The newest package linked from the official page, then known packages as a fallback.</summary>
    private static async Task<List<string>> VbCableUrlsAsync()
    {
        const string baseUrl = "https://download.vb-audio.com/Download_CABLE/VBCABLE_Driver_Pack{0}.zip";
        var urls = new List<string>();
        try
        {
            string html = await Http.GetStringAsync("https://vb-audio.com/Cable/");
            int newest = Regex.Matches(html, @"VBCABLE_Driver_Pack(\d+)\.zip")
                .Select(m => int.Parse(m.Groups[1].Value))
                .DefaultIfEmpty(0)
                .Max();
            if (newest > 0) urls.Add(string.Format(baseUrl, newest));
        }
        catch (Exception)
        {
            // the page is only a hint; the known packages below still work
        }
        foreach (int pack in new[] { 45, 43 })
        {
            string url = string.Format(baseUrl, pack);
            if (!urls.Contains(url)) urls.Add(url);
        }
        return urls;
    }

    /// <summary>Downloads Google's platform-tools into %LOCALAPPDATA%\MicBridge; returns the path of adb.exe.</summary>
    public static async Task<string> DownloadAdbAsync()
    {
        Directory.CreateDirectory(TempRoot);
        Directory.CreateDirectory(AdbRoot);
        string zip = Path.Combine(TempRoot, "platform-tools.zip");
        await DownloadAsync("https://dl.google.com/android/repository/platform-tools-latest-windows.zip", zip);
        ZipFile.ExtractToDirectory(zip, AdbRoot, overwriteFiles: true);
        string adb = Path.Combine(AdbRoot, "platform-tools", "adb.exe");
        return File.Exists(adb) ? adb : throw new FileNotFoundException(Tr.T("adb.exe не знайдено в архіві"));
    }

    /// <summary>
    /// Runs a program with administrator rights (Windows asks for confirmation).
    /// Returns its exit code, or null if the user said no.
    /// </summary>
    public static async Task<int?> RunElevatedAsync(string file, string args, bool hidden)
    {
        try
        {
            using Process? p = Process.Start(new ProcessStartInfo(file, args)
            {
                UseShellExecute = true,
                Verb = "runas",
                WorkingDirectory = Path.GetDirectoryName(file) is { Length: > 0 } d ? d : Environment.CurrentDirectory,
                WindowStyle = hidden ? ProcessWindowStyle.Hidden : ProcessWindowStyle.Normal,
            });
            if (p == null) return null;
            await p.WaitForExitAsync();
            return p.ExitCode;
        }
        catch (Win32Exception)
        {
            return null; // UAC prompt declined
        }
    }

    private static async Task DownloadAsync(string url, string path)
    {
        using HttpResponseMessage response = await Http.GetAsync(url, HttpCompletionOption.ResponseHeadersRead);
        response.EnsureSuccessStatusCode();
        await using FileStream file = File.Create(path);
        await response.Content.CopyToAsync(file);
    }
}
