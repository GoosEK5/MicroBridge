using System;
using System.Collections.Generic;
using System.Linq;
using System.Runtime.InteropServices;
using System.Text;

namespace MicBridge.Services;

/// <summary>
/// Notices an Android phone with USB debugging on before ADB is even installed. Windows lists every
/// USB interface with "compatible IDs" built from its class codes, and the ADB interface of every
/// Android phone has the same ones: vendor class 0xFF, subclass 0x42, protocol 0x01. Windows shows it
/// whether or not a driver is installed, so a plain SetupAPI scan is enough.
/// </summary>
public static class UsbDevices
{
    /// <summary>True when some connected USB device exposes an ADB interface. Never throws.</summary>
    public static bool AdbInterfacePresent()
    {
        try
        {
            return CompatibleIds().Any(IsAdbInterface);
        }
        catch
        {
            return false;
        }
    }

    /// <summary>How many USB devices Windows reports, for the self-test.</summary>
    public static int CountDevices()
    {
        try
        {
            return Scan().Count;
        }
        catch
        {
            return -1;
        }
    }

    public static bool IsAdbInterface(string compatibleId) =>
        compatibleId.Contains("Class_FF&SubClass_42&Prot_01", StringComparison.OrdinalIgnoreCase);

    private static IEnumerable<string> CompatibleIds() => Scan().SelectMany(ids => ids);

    /// <summary>Compatible IDs of every present device Windows enumerated on the USB bus.</summary>
    private static List<string[]> Scan()
    {
        var result = new List<string[]>();
        IntPtr set = SetupDiGetClassDevs(IntPtr.Zero, "USB", IntPtr.Zero, DigcfPresent | DigcfAllClasses);
        if (set == InvalidHandle) return result;
        try
        {
            var data = new SpDevinfoData { Size = (uint)Marshal.SizeOf<SpDevinfoData>() };
            for (uint i = 0; SetupDiEnumDeviceInfo(set, i, ref data); i++)
                result.Add(ReadMultiString(set, ref data, SpdrpCompatibleIds));
        }
        finally
        {
            SetupDiDestroyDeviceInfoList(set);
        }
        return result;
    }

    private static string[] ReadMultiString(IntPtr set, ref SpDevinfoData data, uint property)
    {
        SetupDiGetDeviceRegistryProperty(set, ref data, property, out _, null, 0, out uint needed);
        if (needed == 0) return Array.Empty<string>();
        var buffer = new byte[needed];
        if (!SetupDiGetDeviceRegistryProperty(set, ref data, property, out _, buffer, needed, out _)) return Array.Empty<string>();
        return Encoding.Unicode.GetString(buffer).Split('\0', StringSplitOptions.RemoveEmptyEntries);
    }

    private const uint DigcfPresent = 0x2;
    private const uint DigcfAllClasses = 0x4;
    private const uint SpdrpCompatibleIds = 0x2;
    private static readonly IntPtr InvalidHandle = new(-1);

    [StructLayout(LayoutKind.Sequential)]
    private struct SpDevinfoData
    {
        public uint Size;
        public Guid ClassGuid;
        public uint DevInst;
        public IntPtr Reserved;
    }

    [DllImport("setupapi.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern IntPtr SetupDiGetClassDevs(IntPtr classGuid, string enumerator, IntPtr parent, uint flags);

    [DllImport("setupapi.dll", SetLastError = true)]
    private static extern bool SetupDiEnumDeviceInfo(IntPtr set, uint index, ref SpDevinfoData data);

    [DllImport("setupapi.dll", CharSet = CharSet.Unicode, SetLastError = true)]
    private static extern bool SetupDiGetDeviceRegistryProperty(
        IntPtr set, ref SpDevinfoData data, uint property, out uint regType, byte[]? buffer, uint size, out uint needed);

    [DllImport("setupapi.dll", SetLastError = true)]
    private static extern bool SetupDiDestroyDeviceInfoList(IntPtr set);
}
