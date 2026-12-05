using System;
using System.Diagnostics;
using System.IO;
using System.Net.Http;
using System.Security.Cryptography;
using System.Text.Json;
using System.Threading.Tasks;

namespace MicBridge.Services;

/// <summary>
/// Updates from this project's GitHub releases. The new MicBridge.exe is downloaded next to the
/// settings, checked against the SHA-256 GitHub reports, then swapped in: Windows lets a running
/// exe be renamed, so the old one becomes MicBridge.exe.old (deleted on the next start) and the
/// new one takes its place; the app then restarts itself.
/// </summary>
public static class Updater
{
    private const string Latest = "https://api.github.com/repos/GoosEK5/MicroBridge/releases/latest";
    private const string AssetName = "MicBridge.exe";

    public sealed record Release(string Version, int Code, string Codename, string Notes, string Url, long Size, string? Sha256)
    {
        public bool IsMajor => Code / 10000 > AppVersion.Code / 10000;
        public string Display => AppVersion.Format(Version, Codename);
    }

    private static readonly HttpClient Http = CreateHttp();

    private static HttpClient CreateHttp()
    {
        var http = new HttpClient { Timeout = TimeSpan.FromMinutes(5) };
        http.DefaultRequestHeaders.UserAgent.ParseAdd("MicBridge/" + AppVersion.Number + " (Windows)");
        return http;
    }

    public static string ExePath => Environment.ProcessPath ?? Path.Combine(AppContext.BaseDirectory, AssetName);

    private static string DownloadDir =>
        Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "MicBridge", "update");

    /// <summary>Updating only makes sense for the published single exe, not for `dotnet run`.</summary>
    public static bool Supported =>
        !Path.GetFileNameWithoutExtension(ExePath).Equals("dotnet", StringComparison.OrdinalIgnoreCase);

    /// <summary>The newest release if it is newer than this app; null if up to date.</summary>
    public static async Task<Release?> CheckAsync()
    {
        using var request = new HttpRequestMessage(HttpMethod.Get, Latest);
        request.Headers.Accept.ParseAdd("application/vnd.github+json");
        using HttpResponseMessage response = await Http.SendAsync(request);
        if (!response.IsSuccessStatusCode) throw new HttpRequestException(Tr.T("GitHub відповів {0}", (int)response.StatusCode));

        using JsonDocument doc = JsonDocument.Parse(await response.Content.ReadAsStringAsync());
        JsonElement root = doc.RootElement;
        string tag = root.GetProperty("tag_name").GetString() ?? "";
        int? code = AppVersion.CodeOf(tag);
        if (code == null || code <= AppVersion.Code) return null;

        foreach (JsonElement asset in root.GetProperty("assets").EnumerateArray())
        {
            if (asset.GetProperty("name").GetString() != AssetName) continue;
            string title = root.TryGetProperty("name", out JsonElement n) ? n.GetString() ?? "" : "";
            int open = title.IndexOf('«'), close = title.IndexOf('»');
            string codename = open >= 0 && close > open ? title[(open + 1)..close] : "MicBridge";
            string notes = root.TryGetProperty("body", out JsonElement b) ? (b.GetString() ?? "").Trim() : "";
            string? digest = asset.TryGetProperty("digest", out JsonElement d) ? d.GetString() : null;
            return new Release(
                tag.TrimStart('v'),
                code.Value,
                codename,
                notes.Length > 800 ? notes[..800] + "…" : notes,
                asset.GetProperty("browser_download_url").GetString() ?? throw new InvalidDataException(Tr.T("немає посилання")),
                asset.TryGetProperty("size", out JsonElement s) ? s.GetInt64() : -1,
                digest != null && digest.StartsWith("sha256:", StringComparison.Ordinal) ? digest[7..] : null);
        }
        return null;
    }

    /// <summary>Downloads the new exe, checking its size and SHA-256; returns the file.</summary>
    public static async Task<string> DownloadAsync(Release release, IProgress<double> progress)
    {
        Directory.CreateDirectory(DownloadDir);
        foreach (string old in Directory.GetFiles(DownloadDir)) TryDelete(old);
        string path = Path.Combine(DownloadDir, $"MicBridge-{release.Version}.exe");

        using HttpResponseMessage response = await Http.GetAsync(release.Url, HttpCompletionOption.ResponseHeadersRead);
        response.EnsureSuccessStatusCode();
        long total = release.Size > 0 ? release.Size : response.Content.Headers.ContentLength ?? -1;

        using var sha = IncrementalHash.CreateHash(HashAlgorithmName.SHA256);
        long done = 0;
        await using (Stream input = await response.Content.ReadAsStreamAsync())
        await using (FileStream output = File.Create(path))
        {
            byte[] buf = new byte[81920];
            int read;
            while ((read = await input.ReadAsync(buf)) > 0)
            {
                await output.WriteAsync(buf.AsMemory(0, read));
                sha.AppendData(buf, 0, read);
                done += read;
                if (total > 0) progress.Report(Math.Clamp((double)done / total, 0, 1));
            }
        }

        if (release.Size > 0 && done != release.Size) throw new IOException(Tr.T("файл завантажився не повністю"));
        string actual = Convert.ToHexString(sha.GetHashAndReset());
        if (release.Sha256 != null && !actual.Equals(release.Sha256, StringComparison.OrdinalIgnoreCase))
        {
            TryDelete(path);
            throw new IOException(Tr.T("контрольна сума не збігається"));
        }
        return path;
    }

    /// <summary>
    /// Puts the downloaded exe in place of the running one. If the folder needs administrator
    /// rights (e.g. Program Files), asks for them only when <paramref name="mayElevate"/> is set.
    /// Returns false if the swap did not happen.
    /// </summary>
    public static async Task<bool> InstallAsync(string newExe, bool mayElevate)
    {
        string exe = ExePath;
        string old = exe + ".old";
        try
        {
            Swap(newExe);
            return true;
        }
        catch (UnauthorizedAccessException) when (mayElevate)
        {
            string script =
                $"$ErrorActionPreference='Stop'; " +
                $"if (Test-Path -LiteralPath '{Ps(old)}') {{ Remove-Item -LiteralPath '{Ps(old)}' -Force -ErrorAction SilentlyContinue }}; " +
                $"Move-Item -LiteralPath '{Ps(exe)}' -Destination '{Ps(old)}' -Force; " +
                $"try {{ Copy-Item -LiteralPath '{Ps(newExe)}' -Destination '{Ps(exe)}' -Force }} " +
                $"catch {{ Move-Item -LiteralPath '{Ps(old)}' -Destination '{Ps(exe)}' -Force; exit 1 }}";
            int? code = await Installers.RunElevatedAsync("powershell.exe",
                "-NoProfile -ExecutionPolicy Bypass -Command \"" + script.Replace("\"", "\\\"") + "\"", hidden: true);
            if (code != 0) return false;
            TryDelete(newExe);
            return true;
        }
        catch (Exception) when (!mayElevate)
        {
            return false;
        }
    }

    /// <summary>Swaps the exe without asking anything (used when the user quits MicBridge).</summary>
    public static bool InstallQuietly(string newExe)
    {
        try
        {
            Swap(newExe);
            return true;
        }
        catch (Exception)
        {
            return false;
        }
    }

    private static void Swap(string newExe)
    {
        string exe = ExePath;
        string old = exe + ".old";
        TryDelete(old);
        File.Move(exe, old);
        try
        {
            File.Copy(newExe, exe, overwrite: true);
        }
        catch (Exception)
        {
            File.Move(old, exe); // put the working version back
            throw;
        }
        TryDelete(newExe);
    }

    /// <summary>Starts the new version; it waits until this copy has exited.</summary>
    public static void Restart()
    {
        Process.Start(new ProcessStartInfo(ExePath, "--updated") { UseShellExecute = false });
    }

    /// <summary>Removes what the previous update left behind.</summary>
    public static void Cleanup()
    {
        TryDelete(ExePath + ".old");
        try
        {
            if (Directory.Exists(DownloadDir))
                foreach (string f in Directory.GetFiles(DownloadDir)) TryDelete(f);
        }
        catch (Exception) { }
    }

    private static string Ps(string path) => path.Replace("'", "''");

    private static void TryDelete(string path)
    {
        try { if (File.Exists(path)) File.Delete(path); }
        catch (Exception) { }
    }
}
