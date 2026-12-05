#!/usr/bin/env bash
# Sets up Panes email notifications: asks for the address and password, writes mail.json, sends a test email,
# then restarts the server. Run: bash server/mail-setup.sh
read -rp "Email address to send from: " EMAIL
read -rsp "Password (for Gmail, an app password): " PASS; echo
DOMAIN="${EMAIL##*@}"; DOMAIN="${DOMAIN,,}"
case "$DOMAIN" in
  gmail.com|googlemail.com) HOST=smtp.gmail.com; PORT=465 ;;
  yahoo.com) HOST=smtp.mail.yahoo.com; PORT=465 ;;
  zoho.com|zohomail.com) HOST=smtp.zoho.com; PORT=465 ;;
  icloud.com|me.com|mac.com) HOST=smtp.mail.me.com; PORT=587 ;;
  outlook.com|hotmail.com|live.com) HOST=smtp-mail.outlook.com; PORT=587 ;;
  *) read -rp "SMTP server for $DOMAIN (e.g. smtp.$DOMAIN): " HOST; read -rp "Port [465]: " PORT; PORT=${PORT:-465} ;;
esac
[ "$PORT" = 465 ] && SCHEME=smtps || SCHEME=smtp
F=${MAIL_JSON:-/opt/eaglercraft-saves/mail.json}
sudo env EMAIL="$EMAIL" PASS="$PASS" HOST="$HOST" PORT="$PORT" SCHEME="$SCHEME" F="$F" node -e '
const e = process.env;
require("fs").writeFileSync(e.F, JSON.stringify({
  smtp: e.SCHEME + "://" + encodeURIComponent(e.EMAIL) + ":" + encodeURIComponent(e.PASS) + "@" + e.HOST + ":" + e.PORT,
  from: "Panes <" + e.EMAIL + ">", publicUrl: "https://infoforscholars.com" }, null, 2) + "\n");'
sudo chown www-data "$F" 2>/dev/null; sudo chmod 600 "$F"
echo "Saved $F. Sending a test email to $EMAIL…"
printf 'From: Panes <%s>\r\nTo: %s\r\nSubject: Panes email test\r\n\r\nPanes can send email. Players can now turn on notifications in Settings.\r\n' "$EMAIL" "$EMAIL" > /tmp/panes-test.eml
if curl -sS --ssl-reqd --url "$SCHEME://$HOST:$PORT" --user "$EMAIL:$PASS" --mail-from "$EMAIL" --mail-rcpt "$EMAIL" -T /tmp/panes-test.eml; then
  echo "Test email sent. Check your inbox."
  sudo systemctl restart eaglercraft-saves && echo "Server restarted with email on."
else
  echo "The test email failed, so the email or password is probably wrong. For Gmail, use an app password: https://myaccount.google.com/apppasswords"
fi
rm -f /tmp/panes-test.eml
