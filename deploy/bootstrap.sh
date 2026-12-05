#!/usr/bin/env bash
set -euo pipefail
umask 077
exec 9>"$HOME/.fufid-deploy.lock"
flock -n 9
root="$HOME/fufid"
release="$root/releases/${1:?release ID required}"
[[ "$1" =~ ^[a-f0-9]{16}$ ]]
state="$root/state"
mkdir -p "$state"
cd "$release"
if [[ ! -s "$state/settings.env" ]]; then
    openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$state/oidc.pem"
    {
        printf 'export DJANGO_SECRET_KEY=%q\n' "$(openssl rand -hex 48)"
        printf 'export ACCOUNTS_ISSUER=https://%s.eu.pythonanywhere.com\n' "$(id -un | tr '[:upper:]' '[:lower:]')"
        printf 'export ACCOUNTS_DATABASE=%q\n' "$state/db.sqlite3"
        printf 'export ACCOUNTS_OIDC_KEY=%q\n' "$state/oidc.pem"
        printf 'export ACCOUNTS_BACKUP_KEY=%q\n' "$state/backup.key"
    } > "$state/settings.env.tmp"
    mv "$state/settings.env.tmp" "$state/settings.env"
fi
source "$state/settings.env"
requirements_hash="$(sha256sum requirements.txt | cut -d ' ' -f1)"
venv="$root/venvs/$requirements_hash"
if [[ ! -f "$venv/.ready" ]]; then
    python3.12 -m venv "$venv"
    "$venv/bin/python" -m pip install --no-cache-dir -r requirements.txt
    touch "$venv/.ready"
fi
py="$venv/bin/python"
if [[ ! -s "$ACCOUNTS_BACKUP_KEY" ]]; then
    "$py" -c 'from cryptography.fernet import Fernet; print(Fernet.generate_key().decode())' > "$ACCOUNTS_BACKUP_KEY"
fi
if [[ -z "${ACCOUNTS_MFA_KEY_FILE:-}" ]]; then
    ACCOUNTS_MFA_KEY_FILE="$state/mfa.key"
    if [[ ! -s "$ACCOUNTS_MFA_KEY_FILE" ]]; then
        "$py" -c 'from cryptography.fernet import Fernet; print(Fernet.generate_key().decode("ascii"))' > "$ACCOUNTS_MFA_KEY_FILE.tmp"
        mv "$ACCOUNTS_MFA_KEY_FILE.tmp" "$ACCOUNTS_MFA_KEY_FILE"
    fi
    cp "$state/settings.env" "$state/settings.env.mfa"
    printf '\nexport ACCOUNTS_MFA_KEY_FILE=%q\n' "$ACCOUNTS_MFA_KEY_FILE" >> "$state/settings.env.mfa"
    mv "$state/settings.env.mfa" "$state/settings.env"
fi
export ACCOUNTS_MFA_KEY_FILE
if [[ -f "$ACCOUNTS_DATABASE" ]]; then
    "$py" deploy/backup.py backup "$ACCOUNTS_DATABASE" "$state/pre-$1-$(date +%s).enc"
fi
"$py" manage.py check --deploy --fail-level WARNING
"$py" manage.py migrate --noinput
"$py" manage.py createcachetable
"$py" manage.py collectstatic --noinput
printf '%s\n' "$requirements_hash" > "$state/ready-$1"
printf 'ACCOUNTS_READY %s\n' "$1"
