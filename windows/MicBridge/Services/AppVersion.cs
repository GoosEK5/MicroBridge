using System;
using System.IO;
using System.Reflection;

namespace MicBridge.Services;

/// <summary>
/// The version from version.properties (built into the exe): big updates get a treat name
/// («Пампушка», «Вареник» …), small ones only change the numbers.
/// </summary>
public static class AppVersion
{
    public static string Number { get; }
    public static string Codename { get; }

    static AppVersion()
    {
        string number = Assembly.GetExecutingAssembly().GetName().Version?.ToString(3) ?? "0.0.0";
        string codename = "MicBridge";
        try
        {
            using Stream? s = Assembly.GetExecutingAssembly().GetManifestResourceStream("version.properties");
            if (s != null)
            {
                using var reader = new StreamReader(s);
                string? line;
                while ((line = reader.ReadLine()) != null)
                {
                    line = line.Trim();
                    if (line.StartsWith("version=", StringComparison.Ordinal)) number = line[8..].Trim();
                    else if (line.StartsWith("codename=", StringComparison.Ordinal)) codename = line[9..].Trim();
                }
            }
        }
        catch (Exception)
        {
            // keep the assembly version
        }
        Number = number;
        Codename = codename;
    }

    public static int Code => CodeOf(Number) ?? 0;

    public static string Display => Format(Number, Codename);

    /// <summary>«Пампушка» 1.0, «Пампушка» 1.0.1, «Вареник» 2.0 …</summary>
    public static string Format(string number, string codename)
    {
        number = number.TrimStart('v');
        string[] p = number.Split('.');
        string shown = p.Length == 3 && p[2] == "0" ? p[0] + "." + p[1] : number;
        return $"«{codename}» {shown}";
    }

    /// <summary>1.2.3 → 10203; null if it is not three numbers.</summary>
    public static int? CodeOf(string version)
    {
        string[] p = version.TrimStart('v').Split('.');
        if (p.Length != 3) return null;
        if (!int.TryParse(p[0], out int a) || !int.TryParse(p[1], out int b) || !int.TryParse(p[2], out int c)) return null;
        return a * 10000 + b * 100 + c;
    }
}
