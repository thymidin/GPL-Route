#!/bin/bash
# Crée la clé de signature unique de GPL Route et l'enregistre dans les secrets du dépôt.
# À lancer une seule fois, sur le Mac. Sans cette clé, plus aucune mise à jour ne pourra s'installer : la sauvegarder.
set -euo pipefail
DEPOT=thymidin/GPL-Route
DOSSIER="$HOME/Documents/GPL-Route-cle"
CLE="$DOSSIER/gplroute.p12"

if [ -e "$CLE" ]; then
  echo "La clé existe déjà : $CLE"
  PASSE="$(cat "$DOSSIER/mot-de-passe.txt")"
else
  KEYTOOL="/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/keytool"
  if [ ! -x "$KEYTOOL" ]; then KEYTOOL="$(/usr/libexec/java_home 2>/dev/null || true)/bin/keytool"; fi
  [ -x "$KEYTOOL" ] || { echo "keytool introuvable : installe Android Studio ou un JDK" >&2; exit 1; }
  mkdir -p "$DOSSIER" && chmod 700 "$DOSSIER"
  PASSE="$(openssl rand -hex 24)"
  PASSE="$PASSE" "$KEYTOOL" -genkeypair -keystore "$CLE" -storetype PKCS12 -storepass:env PASSE -keypass:env PASSE \
    -alias gplroute -keyalg RSA -keysize 4096 -validity 20000 -dname "CN=GPL Route" 2>/dev/null
  printf '%s' "$PASSE" > "$DOSSIER/mot-de-passe.txt"
  chmod 600 "$DOSSIER"/*
  echo "Clé créée : $CLE"
fi

if command -v gh >/dev/null && gh auth status >/dev/null 2>&1; then
  base64 < "$CLE" | tr -d '\n' | gh secret set CLE_BASE64 -R "$DEPOT"
  printf '%s' "$PASSE" | gh secret set CLE_MOT_DE_PASSE -R "$DEPOT"
  echo "Secrets enregistrés sur GitHub."
else
  open "https://github.com/$DEPOT/settings/secrets/actions/new"
  base64 < "$CLE" | tr -d '\n' | pbcopy
  read -r -p "1/2 Dans la page ouverte : nom CLE_BASE64, colle la valeur (déjà copiée), Add secret. Puis Entrée ici. " _ </dev/tty
  open "https://github.com/$DEPOT/settings/secrets/actions/new"
  printf '%s' "$PASSE" | pbcopy
  read -r -p "2/2 Même chose : nom CLE_MOT_DE_PASSE, colle la valeur. Puis Entrée ici. " _ </dev/tty
  printf '' | pbcopy
fi
echo "Terminé. Sauvegarde le dossier $DOSSIER ailleurs que sur ce Mac."
