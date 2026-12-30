# Première configuration Wi-Fi

Le contrôleur d’origine utilise ESPTouch v1. Si le boîtier est déjà connecté, commence par la recherche du boîtier pour éviter de rediffuser le mot de passe. Ne réinitialise pas une installation qui fonctionne pour essayer l’application.

## Utilisation

1. Pour un premier appairage, vérifie que le module du boîtier est un Espressif ESP8266 ou ESP32 et qu’il est déjà en attente d’association.
2. Connecte le téléphone au réseau Wi-Fi 2,4 GHz qui accueillera le boîtier. L’écran vérifie la connexion Wi-Fi active, la fréquence et la présence d’une adresse IPv4. Un VPN ou un point d’accès sur une autre bande empêche la configuration.
3. Dans l’écran de configuration, autorise la lecture du Wi-Fi. Android peut exiger la localisation précise et l’activation du service de localisation pour exposer le nom du réseau et l’identifiant du point d’accès. L’application ne demande pas les coordonnées du téléphone. Tu peux révoquer cette autorisation après la configuration.
4. Vérifie le nom du réseau. Saisis son mot de passe de 8 à 63 octets dans l’application, seulement si les conditions de confidentialité conviennent.
5. Après la confirmation, garde l’écran ouvert. Le SDK diffuse les informations pendant environ 45 secondes au maximum et attend une réponse pendant 15 secondes supplémentaires. Quitter l’écran ou toucher « Annuler l’appairage » interrompt la tâche. Une réponse ESPTouch ne confirme pas à elle seule qu’il s’agit du bon boîtier. La recherche Quadstellar doit ensuite l’identifier.

**Confidentialité.** ESPTouch v1, dans le mode attendu par l’application d’origine, diffuse le mot de passe sans chiffrement applicatif. Des appareils à proximité pourraient le lire. Utilise de préférence un réseau dédié dont tu contrôles l’environnement. Aucun identifiant Wi-Fi ni mot de passe n’est écrit dans les fichiers ou journaux de l’application. La saisie automatique et la sauvegarde du champ sont désactivées. Le champ est vidé à l’envoi ou à la sortie et le tableau d’octets du mot de passe est effacé en fin de tâche. Cela ne garantit pas l’effacement immédiat de toutes les copies en mémoire du système ou du clavier.

## Intégration et origine

- Sources officielles de la [bibliothèque Espressif ESPTouch v1.1.2](https://github.com/EspressifApp/EsptouchForAndroid/tree/370face1de6f22bfd9fc70abfc9e31d13c228d56/esptouch). Les fichiers récupérés ont été comparés aux objets Git d’origine avant adaptation. [Licence d’Espressif](https://github.com/EspressifApp/EsptouchForAndroid/blob/370face1de6f22bfd9fc70abfc9e31d13c228d56/LICENSE) limitée aux ESP8266 et ESP32. Conserver intégralement assets/ESPTouch-LICENSE.txt dans les sources et l’APK.
- Le code de la bibliothèque se trouve dans le paquet com.espressif.iot.esptouch. Les adaptations locales retirent les traces, remplacent les constantes générées par Gradle, lient les deux sockets au Wi-Fi choisi et assurent leur fermeture lors de l’annulation. Le format ESPTouch v1 reste celui du fournisseur. [Différences entre v1 et v2 selon Espressif](https://github.com/espressif/ESP8266_RTOS_SDK/blob/master/examples/wifi/smart_config/README.md).
- PairActivity est interne à l’application. Elle s’appuie sur INTERNET, ACCESS_NETWORK_STATE, ACCESS_WIFI_STATE et CHANGE_WIFI_MULTICAST_STATE, puis demande ACCESS_COARSE_LOCATION et ACCESS_FINE_LOCATION à l’initiative de l’utilisateur. [API WifiInfo d’Android](https://developer.android.com/reference/android/net/wifi/WifiInfo). La lecture Wi-Fi reste alignée sur WifiManager.getConnectionInfo() du SDK v1, API dépréciée depuis Android 12.
- Limites actuelles de la première configuration. Réseau 2,4 GHz direct avec IPv4 et nom de réseau lisible en UTF-8. Les réseaux ouverts, les mots de passe hexadécimaux bruts de 64 caractères et les portails captifs ne sont pas pris en charge dans cet écran. La configuration radio reste à valider sur matériel réel.
