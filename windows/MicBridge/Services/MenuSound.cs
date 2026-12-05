using System;
using System.Collections.Generic;
using System.IO;
using System.Linq;
using System.Media;
using System.Text.RegularExpressions;
using Microsoft.Win32;

namespace MicBridge.Services;

/// <summary>
/// Menu clicks for the retro theme. If Half-Life is installed through Steam on this PC, its own menu
/// sounds are played straight from the game folder; nothing from the game is shipped with MicBridge.
/// Otherwise a short blip made from scratch plays instead.
/// </summary>
public static class MenuSound
{
    private static readonly object Gate = new();
    private static bool _loaded;
    private static SoundPlayer? _select;
    private static SoundPlayer? _move;
    private static DateTime _lastMove = DateTime.MinValue;

    /// <summary>Whether the sounds come from the user's own Half-Life copy (shown in the settings).</summary>
    public static bool FromGame { get; private set; }

    public static void Select() => Play(isSelect: true);

    public static void Move()
    {
        // hovering quickly over the menu should not turn into a buzz
        if ((DateTime.UtcNow - _lastMove).TotalMilliseconds < 70) return;
        _lastMove = DateTime.UtcNow;
        Play(isSelect: false);
    }

    private static void Play(bool isSelect)
    {
        try
        {
            EnsureLoaded();
            (isSelect ? _select : _move)?.Play(); // async; a new sound cuts the previous one
        }
        catch (Exception)
        {
            // no sound device: the menu works the same
        }
    }

    private static void EnsureLoaded()
    {
        lock (Gate)
        {
            if (_loaded) return;
            _loaded = true;
            string? gameSelect = null, gameMove = null;
            try
            {
                foreach (string dir in GameSoundFolders())
                {
                    string[] files = Directory.GetFiles(dir, "launch_*.wav");
                    gameSelect ??= Pick(files, "launch_select2", "launch_select1", "launch_select");
                    gameMove ??= Pick(files, "launch_glow1", "launch_dnmenu1", "launch_upmenu1", "launch_glow");
                    if (gameSelect != null && gameMove != null) break;
                }
            }
            catch (Exception)
            {
                // no Steam, no game, no access: use our own blips
            }

            FromGame = gameSelect != null;
            _select = Load(gameSelect) ?? FromBytes(Blip(420, 210, 0.12, 0.30));
            _move = Load(gameMove) ?? FromBytes(Blip(740, 1180, 0.05, 0.14));
        }
    }

    private static string? Pick(string[] files, params string[] names)
    {
        foreach (string name in names)
        {
            string? match = files.FirstOrDefault(f =>
                Path.GetFileNameWithoutExtension(f).StartsWith(name, StringComparison.OrdinalIgnoreCase));
            if (match != null) return match;
        }
        return null;
    }

    private static SoundPlayer? Load(string? path)
    {
        if (path == null) return null;
        try
        {
            var p = new SoundPlayer(path);
            p.Load();
            return p;
        }
        catch (Exception)
        {
            return null;
        }
    }

    private static SoundPlayer FromBytes(byte[] wav)
    {
        var p = new SoundPlayer(new MemoryStream(wav));
        p.Load();
        return p;
    }

    /// <summary>Folders where Steam's Half-Life keeps its menu sounds, in every Steam library.</summary>
    private static IEnumerable<string> GameSoundFolders()
    {
        string? steam = Registry.GetValue(@"HKEY_CURRENT_USER\Software\Valve\Steam", "SteamPath", null) as string;
        if (string.IsNullOrEmpty(steam)) yield break;
        var libraries = new List<string> { steam };
        string vdf = Path.Combine(steam, "steamapps", "libraryfolders.vdf");
        if (File.Exists(vdf))
        {
            foreach (Match m in Regex.Matches(File.ReadAllText(vdf), "\"path\"\\s+\"([^\"]+)\""))
                libraries.Add(m.Groups[1].Value.Replace(@"\\", @"\"));
        }
        foreach (string lib in libraries.Distinct(StringComparer.OrdinalIgnoreCase))
        {
            string game = Path.Combine(lib, "steamapps", "common", "Half-Life");
            foreach (string sub in new[] { "valve", "valve_hd", "valve_downloads" })
            {
                foreach (string folder in new[] { "common", "ui" })
                {
                    string dir = Path.Combine(game, sub, "sound", folder);
                    if (Directory.Exists(dir)) yield return dir;
                }
            }
        }
    }

    /// <summary>A short square-wave sweep, softened, as a 16-bit mono WAV.</summary>
    private static byte[] Blip(double from, double to, double seconds, double volume)
    {
        const int rate = 44100;
        int n = (int)(rate * (seconds + 0.08));
        var pcm = new short[n];
        double phase = 0, smooth = 0;
        for (int i = 0; i < n; i++)
        {
            double t = (double)i / rate;
            double k = Math.Min(1, t / seconds);
            double f = from * Math.Pow(to / from, k);
            phase += f / rate;
            double square = phase % 1.0 < 0.5 ? 1 : -1;
            smooth += (square - smooth) * 0.35; // a simple low-pass takes the edge off
            double env = t < 0.006 ? t / 0.006 : Math.Exp(-(t - 0.006) / (seconds * 0.45));
            pcm[i] = (short)(smooth * env * volume * 32767);
        }

        using var ms = new MemoryStream();
        using (var w = new BinaryWriter(ms, System.Text.Encoding.ASCII, leaveOpen: true))
        {
            int data = n * 2;
            w.Write("RIFF"u8.ToArray());
            w.Write(36 + data);
            w.Write("WAVE"u8.ToArray());
            w.Write("fmt "u8.ToArray());
            w.Write(16);
            w.Write((short)1);
            w.Write((short)1);
            w.Write(rate);
            w.Write(rate * 2);
            w.Write((short)2);
            w.Write((short)16);
            w.Write("data"u8.ToArray());
            w.Write(data);
            foreach (short s in pcm) w.Write(s);
        }
        return ms.ToArray();
    }
}
