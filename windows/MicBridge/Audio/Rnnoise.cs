using System;
using System.IO;
using System.Runtime.InteropServices;
using System.Security.Cryptography;

namespace MicBridge.Audio;

/// <summary>
/// RNNoise 0.2 (Xiph.Org, BSD licence): a small neural network that removes background noise
/// from speech, 480 samples (10 ms at 48 kHz) at a time — exactly one packet from the phone.
/// rnnoise.dll is built from the official sources by the GitHub build and embedded in
/// MicBridge.exe; it is unpacked to %LOCALAPPDATA%\MicBridge\native on first use.
/// </summary>
internal sealed class Rnnoise : IDisposable
{
    public const int FrameSize = 480;
    private const string Lib = "rnnoise";

    private static readonly object LoadLock = new();
    private static bool _tried;
    private static IntPtr _library;

    private IntPtr _state;

    private Rnnoise(IntPtr state) => _state = state;

    /// <summary>False in a build without the embedded library (e.g. a local build).</summary>
    public static bool IsAvailable => EnsureLoaded();

    public static Rnnoise? TryCreate()
    {
        if (!EnsureLoaded()) return null;
        try
        {
            IntPtr state = rnnoise_create(IntPtr.Zero);
            return state == IntPtr.Zero ? null : new Rnnoise(state);
        }
        catch (Exception)
        {
            return null;
        }
    }

    /// <summary>Input and output in 16-bit scale (±32768), 480 samples each.</summary>
    public void Process(float[] output, float[] input) => rnnoise_process_frame(_state, output, input);

    public void Dispose()
    {
        if (_state == IntPtr.Zero) return;
        rnnoise_destroy(_state);
        _state = IntPtr.Zero;
    }

    private static bool EnsureLoaded()
    {
        lock (LoadLock)
        {
            if (_tried) return _library != IntPtr.Zero;
            _tried = true;
            try
            {
                using Stream? resource = typeof(Rnnoise).Assembly.GetManifestResourceStream("rnnoise.dll");
                if (resource == null) return false;
                using var memory = new MemoryStream();
                resource.CopyTo(memory);
                byte[] bytes = memory.ToArray();

                string dir = Path.Combine(
                    Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), "MicBridge", "native");
                Directory.CreateDirectory(dir);
                string path = Path.Combine(dir, "rnnoise-" + Convert.ToHexString(SHA256.HashData(bytes)).Substring(0, 12) + ".dll");
                if (!File.Exists(path)) File.WriteAllBytes(path, bytes);

                _library = NativeLibrary.Load(path);
                NativeLibrary.SetDllImportResolver(typeof(Rnnoise).Assembly,
                    (name, assembly, searchPath) => name == Lib ? _library : IntPtr.Zero);
                return true;
            }
            catch (Exception)
            {
                _library = IntPtr.Zero;
                return false;
            }
        }
    }

    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)]
    private static extern IntPtr rnnoise_create(IntPtr model);

    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)]
    private static extern void rnnoise_destroy(IntPtr state);

    [DllImport(Lib, CallingConvention = CallingConvention.Cdecl)]
    private static extern float rnnoise_process_frame(IntPtr state, float[] output, float[] input);
}
