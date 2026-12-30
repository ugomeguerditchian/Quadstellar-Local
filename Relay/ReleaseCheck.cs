using System;
using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.Net.Http;
using System.Security;
using System.Text.Json;
using System.Threading.Tasks;
using System.Windows;
using Microsoft.Win32;

namespace Quadstellar;

/// <summary>Appels sur le Dispatcher. Seuls la préférence et l'horodatage sont persistés.</summary>
internal static class ReleaseCheck
{
    private const string Key = @"HKEY_CURRENT_USER\Software\QuadstellarLocal";
    private const string Repository = "ugomeguerditchian/Quadstellar-Local";
    private const string Title = "Mises à jour de Quadstellar Local";
    private static readonly Version Installed = new(typeof(ReleaseCheck).Assembly.GetName().Version!.ToString(3));
    private static readonly HttpClient Client = new(new HttpClientHandler
    {
        AllowAutoRedirect = false,
        UseCookies = false,
        UseDefaultCredentials = false
    })
    {
        Timeout = TimeSpan.FromSeconds(7),
        MaxResponseContentBufferSize = 1024 * 1024,
        DefaultRequestHeaders =
        {
            { "User-Agent", $"Quadstellar-Local/{Installed}" },
            { "Accept", "application/vnd.github+json" }
        }
    };

    private static bool _enabled = Read("AutoCheckUpdates") is not 0;
    private static long _lastCheck = Read("LastUpdateCheckUtc") is long ticks ? ticks : 0;
    private static bool _checking, _manual;
    private static Version? _pending;

    internal static bool Enabled
    {
        get => _enabled;
        set
        {
            _enabled = value;
            if (!value) _pending = null;
            Save("AutoCheckUpdates", value ? 1 : 0, RegistryValueKind.DWord);
        }
    }

    private static object? Read(string name)
    {
        try { return Registry.GetValue(Key, name, null); }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException or SecurityException)
        { return null; }
    }

    private static void Save(string name, object value, RegistryValueKind kind)
    {
        try { Registry.SetValue(Key, name, value, kind); }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException or SecurityException)
        { /* La préférence et la limite restent actives pour cette session. */ }
    }

    // Toute URL reçue de l'API est ignorée. La version doit être canonique, sans suffixe.
    private static Version? WindowsUpdate(JsonElement release)
    {
        if (!release.TryGetProperty("draft", out var draft) || draft.ValueKind != JsonValueKind.False ||
            !release.TryGetProperty("prerelease", out var preview) || preview.ValueKind != JsonValueKind.False ||
            !release.TryGetProperty("tag_name", out var name) || name.GetString() is not string tag ||
            !tag.StartsWith('v') || !Version.TryParse(tag.AsSpan(1), out var version) ||
            version.Build < 0 || version.Revision >= 0 || tag != $"v{version}")
            throw new JsonException();
        if (version <= Installed) return null;

        if (release.TryGetProperty("assets", out var assets) && assets.ValueKind == JsonValueKind.Array)
            foreach (var asset in assets.EnumerateArray())
                if (asset.TryGetProperty("name", out var file) &&
                    file.GetString() == $"Quadstellar-Windows-{version}.exe")
                    return version;
        throw new InvalidDataException();
    }

    internal static async Task CheckAsync(Window host, bool manual)
    {
        if (!manual && !Enabled) return;
        if (_checking)
        {
            _manual |= manual;
            return;
        }

        if (_pending is null)
        {
            long now = DateTime.UtcNow.Ticks;
            if (!manual && _lastCheck > 0 && _lastCheck <= now && now - _lastCheck < TimeSpan.TicksPerDay)
                return;
            _lastCheck = now;
            Save("LastUpdateCheckUtc", now, RegistryValueKind.QWord);
            _checking = true;
            _manual = manual;
            string status;
            try
            {
                byte[] json = await Client.GetByteArrayAsync($"https://api.github.com/repos/{Repository}/releases/latest");
                using var document = JsonDocument.Parse(json);
                _pending = WindowsUpdate(document.RootElement);
                status = $"Quadstellar Local {Installed} est à jour.";
            }
            catch (InvalidDataException)
            {
                status = "La dernière version ne propose pas encore le fichier Windows attendu.";
            }
            catch (Exception ex) when (ex is HttpRequestException or OperationCanceledException or
                                       JsonException or InvalidOperationException or IOException)
            {
                status = "Impossible de vérifier les mises à jour sur GitHub. Réessaie plus tard.";
            }
            finally { _checking = false; }

            if (!Enabled && !_manual) { _pending = null; return; }
            if (_pending is null)
            {
                if (_manual && host.IsVisible)
                    MessageBox.Show(host, status, Title, MessageBoxButton.OK, MessageBoxImage.Information);
                return;
            }
        }

        // Au démarrage réduit, le prochain affichage réutilise la réponse, sans nouvel accès réseau.
        if (!host.IsVisible) return;
        Version available = _pending;
        _pending = null;
        if (MessageBox.Show(host,
                $"Quadstellar Local {available} est disponible. Tu utilises la version {Installed}.\n\n" +
                "Ouvrir la page GitHub pour télécharger la mise à jour ?",
                Title, MessageBoxButton.YesNo, MessageBoxImage.Question, MessageBoxResult.No) != MessageBoxResult.Yes)
            return;
        string url = $"https://github.com/{Repository}/releases/tag/v{available}";
        try { Process.Start(new ProcessStartInfo(url) { UseShellExecute = true })?.Dispose(); }
        catch (Exception ex) when (ex is Win32Exception or InvalidOperationException)
        {
            MessageBox.Show(host, $"Ouverture du navigateur impossible.\n\n{url}", Title,
                            MessageBoxButton.OK, MessageBoxImage.Warning);
        }
    }
}
