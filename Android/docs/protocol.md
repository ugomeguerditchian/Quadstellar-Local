# Commandes du Quadstellar Wi-Fi

Le codec Java reconstruit les commandes locales envoyées par QuadStellar V1.3, paquet Android `app.gamer.quadstellar` de code de version 26. Il vise le boîtier à volets motorisés. Il ne communique pas avec le réseau et ne réalise pas l’appairage.

## Utilisation

Les appels à `light`, `lightPower`, `zones`, `fan` et `vents` renvoient uniquement la charge utile. `control(id, mac, millis, payload)` ajoute l’en-tête. Le transport doit cibler le boîtier choisi et n’utiliser que l’identifiant propre à l’installation associée.

| Méthode | Effet attendu | Taille du datagramme de commande |
|---|---|---|
| `light` | Appliquer les réglages globaux, ou déléguer à la carte mère en mode 20 | 48 octets |
| `lightPower` | Allumer ou éteindre les LED, hors mode carte mère | 48 octets |
| `zones` | Appliquer six couleurs dans l’ordre logique des zones 0 à 5 | 98 octets |
| `fan` | Modifier un seul groupe de ventilateurs | 41 octets |
| `vents` | Ouvrir ou fermer les volets | 41 octets |

Le compteur repose sur l’heure Unix en millisecondes divisée par 16, avec un retour à zéro sur 32 bits. Le champ d’identification occupe 20 octets, dont 16 utiles. Le programme attend 32 chiffres hexadécimaux pour l’identifiant et 12 pour l’adresse MAC, sans séparateurs. Il refuse les adresses MAC nulles ou de diffusion.

L’intensité se règle entre 2 et 100. Les composantes RVB sont multipliées par cette intensité, divisées par 100 puis tronquées. Les valeurs d’origine sont 100 pour le champ de finesse et 50 pour la vitesse de l’effet. Le codec conserve la finesse à 100 comme lors de l’application d’une couleur prédéfinie.

| Code | Effet | Disponibilité |
|---|---|---|
| 0 | Fixe | Global et zones |
| 1 | Respiration | Global et zones |
| 6 | Flash | Global et zones |
| 4 | Respiration alternée | Global et zones |
| 9 | Flash alterné | Global et zones |
| 5 | Respiration circulaire | Global et zones |
| 10 | Flash circulaire | Global et zones |
| 18 | Horloge | Global et zones |
| 19 | Horloge 2 | Zones |
| 3 | Sept couleurs | Global |
| 16 | Néon | Global |
| 21 | Horloge multicolore | Global |
| 22 | Flux multicolore | Global |
| 20 | Pilotage par la carte mère | Global, câblage compatible requis |

En mode global, l’ancienne interface désactivait le choix de la couleur pour les codes 3, 16, 21 et 22. Pour les ventilateurs, le canal 0 correspond à l’admission et le canal 1 à l’extraction. Les profils 0, 1 et 2 correspondent à performance, normal et silencieux. Le profil 3 accepte de 0 à 100 dans le protocole. Dans cette version de l’application, le curseur va de 30 à 100 % et commence à 100 %. Les autres profils reprennent dans la trame la dernière consigne mémorisée, initialement 100.

## Vérification hors ligne

Depuis la racine du projet, les deux fichiers Java se compilent avec un JDK récent.

```powershell
javac --release 8 -encoding UTF-8 -d classes app/src/main/java/fr/quadstellar/local/QuadProtocol.java tests/QuadProtocolTest.java
java -cp classes fr.quadstellar.local.QuadProtocolTest
```

Les 36 contrôles couvrent l’en-tête, les charges utiles, les datagrammes complets, le retour à zéro du compteur et le rejet d’entrées invalides. Les valeurs attendues reposent sur la lecture de la V1.3 et un contrôle des instructions Dalvik de `DataControler` avec `dexdump`. Aucun essai physique n’a été réalisé. Une émission UDP réussie ne confirme ni la réception ni l’exécution d’une commande.

Les références utiles dans la décompilation sont `Prefix`, `utils/ByteUtils`, `controler/DataControler`, `net/UdpClient`, `newdevices/Base/TabController`, `newdevices/Base/Light_Controller`, `newdevices/Controller_Light_Color`, `newdevices/Controller_Light_Mode`, `newdevices/Controller_Fan_Intelligent`, `newdevices/Base/Tem_Controller` et la ressource `res/layout/controller_fan.xml`.
