using System;
using System.Globalization;
using System.IO;
using System.Security;
using Microsoft.Win32;

namespace Quadstellar;

/// <summary>UI preferences are independent of pairing, network and lighting data.</summary>
internal static class Language
{
    const string Key = @"HKEY_CURRENT_USER\Software\QuadstellarLocal";
    internal static string Preference { get; set; } = Load();
    internal static bool French => Preference == "fr" ||
        (Preference == "system" && CultureInfo.CurrentUICulture.TwoLetterISOLanguageName == "fr");
    internal static string Text(string english, string french) => French ? french : english;

    static string Load()
    {
        try {
            if (Registry.GetValue(Key, "Language", null) is string s && s is "en" or "fr")
                return s;
        } catch (Exception ex) when (ex is IOException or UnauthorizedAccessException or SecurityException) { }
        return "system";
    }

    internal static bool Save(string value)
    {
        if (value is not ("en" or "fr" or "system")) return false;
        try {
            Registry.SetValue(Key, "Language", value, RegistryValueKind.String);
            Preference = value;
            return true;
        } catch (Exception ex) when (ex is IOException or UnauthorizedAccessException or SecurityException) {
            return false;
        }
    }
}

/// <summary>Keep both translations until we know which device is displaying a status.</summary>
internal readonly record struct Phrase(string English, string French)
{
    internal string Local => Language.Text(English, French);
}
