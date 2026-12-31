using System.Globalization;

namespace Quadstellar;

internal static class Language
{
    internal static string Preference { get; set; } = "system";
    internal static bool French => Preference == "fr" ||
        (Preference == "system" && CultureInfo.CurrentUICulture.TwoLetterISOLanguageName == "fr");
    internal static string Text(string english, string french) => French ? french : english;
}

internal readonly record struct Phrase(string English, string French)
{
    internal string Local => Language.Text(English, French);
}
