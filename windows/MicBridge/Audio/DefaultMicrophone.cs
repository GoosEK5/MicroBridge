using System;
using System.Runtime.InteropServices;
using NAudio.CoreAudioApi;

namespace MicBridge.Audio;

/// <summary>
/// Finds VB-Cable's "CABLE Output" microphone and can make it the Windows default,
/// so apps set to "Default" hear the phone with no settings to change.
/// </summary>
public static class DefaultMicrophone
{
    public static (string? CableId, bool IsDefault) GetState()
    {
        using var enumerator = new MMDeviceEnumerator();
        string? cable = null;
        foreach (MMDevice d in enumerator.EnumerateAudioEndPoints(DataFlow.Capture, DeviceState.Active))
        {
            try
            {
                if (cable == null && d.FriendlyName.Contains("CABLE Output", StringComparison.OrdinalIgnoreCase)) cable = d.ID;
            }
            catch (Exception) { }
            finally { d.Dispose(); }
        }
        if (cable == null) return (null, false);

        try
        {
            using MMDevice current = enumerator.GetDefaultAudioEndpoint(DataFlow.Capture, Role.Console);
            return (cable, current.ID == cable);
        }
        catch (Exception)
        {
            return (cable, false); // no default microphone at all
        }
    }

    public static bool SetDefault(string deviceId)
    {
        try
        {
            var policy = (IPolicyConfig)new PolicyConfigClient();
            for (int role = 0; role < 3; role++) // console, multimedia, communications
            {
                if (policy.SetDefaultEndpoint(deviceId, role) != 0) return false;
            }
            return true;
        }
        catch (Exception)
        {
            return false;
        }
    }

    // Windows' own (undocumented but stable since Windows 7) interface for the default device,
    // the same one the Sound control panel uses. Only SetDefaultEndpoint is called; the methods
    // before it are declared to keep the order of the interface.
    [ComImport]
    [Guid("f8679f50-850a-41cf-9c72-430f290290c8")]
    [InterfaceType(ComInterfaceType.InterfaceIsIUnknown)]
    private interface IPolicyConfig
    {
        [PreserveSig] int GetMixFormat([MarshalAs(UnmanagedType.LPWStr)] string id, IntPtr format);
        [PreserveSig] int GetDeviceFormat([MarshalAs(UnmanagedType.LPWStr)] string id, int useDefault, IntPtr format);
        [PreserveSig] int ResetDeviceFormat([MarshalAs(UnmanagedType.LPWStr)] string id);
        [PreserveSig] int SetDeviceFormat([MarshalAs(UnmanagedType.LPWStr)] string id, IntPtr endpointFormat, IntPtr mixFormat);
        [PreserveSig] int GetProcessingPeriod([MarshalAs(UnmanagedType.LPWStr)] string id, int useDefault, IntPtr defaultPeriod, IntPtr minPeriod);
        [PreserveSig] int SetProcessingPeriod([MarshalAs(UnmanagedType.LPWStr)] string id, IntPtr period);
        [PreserveSig] int GetShareMode([MarshalAs(UnmanagedType.LPWStr)] string id, IntPtr mode);
        [PreserveSig] int SetShareMode([MarshalAs(UnmanagedType.LPWStr)] string id, IntPtr mode);
        [PreserveSig] int GetPropertyValue([MarshalAs(UnmanagedType.LPWStr)] string id, IntPtr key, IntPtr value);
        [PreserveSig] int SetPropertyValue([MarshalAs(UnmanagedType.LPWStr)] string id, IntPtr key, IntPtr value);
        [PreserveSig] int SetDefaultEndpoint([MarshalAs(UnmanagedType.LPWStr)] string id, int role);
        [PreserveSig] int SetEndpointVisibility([MarshalAs(UnmanagedType.LPWStr)] string id, int visible);
    }

    [ComImport]
    [Guid("870af99c-171d-4f9e-af0d-e63df40c2bc9")]
    private class PolicyConfigClient
    {
    }
}
