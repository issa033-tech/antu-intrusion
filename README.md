# Anti-Intrusion (prototype v0.2)
1. Ouvrir le dossier dans Android Studio (Koala+) → Gradle sync.
2. Déployer server/proxy.js (HTTPS) et mettre son URL dans app/build.gradle.kts (PROXY_URL).
3. Fonctions : scan des apps, filtre DNS local (VPN), alertes micro/caméra, avis de Claude.
4. Blocklist : app/src/main/assets/blocklist.txt (ajouter StevenBlack/hosts et AssoEchap/stalkerware-indicators).
Play Store : déclarations QUERY_ALL_PACKAGES, VpnService et foreground service "specialUse", politique de confidentialité, AAB signé.
