#!/bin/bash
# Server startup script of the PRODUCTION Peppol servers (launch template ethicfin-prod-lt).
# Runs once, as root, on first boot. A failure in one section must not stop the following sections.
#
# A production server runs three programs, on the LIVE Peppol network:
#   - the portal and API (ef-api-central), reached as https://app.ethicfin.com
#   - the AS4 gateway (phase4-peppol), reached as https://as4-prod.ethicfin.com
#   - the SMP (phoss-smp, SQL edition), reached as https://smp-prod.ethicfin.com
# The test servers (deploy/ec2-user-data.sh) keep serving the Peppol TEST network, the FTA sandbox
# and the test portal. Nothing on a production server is fetched from the test side.
#
# What comes from the production server image and is never in this script or in git:
#   /home/ubuntu/certs/AP_Certificate_pkcs12.p12   production Access Point certificate
#   /home/ubuntu/certs/gateway.env                 its passwords and the gateway API token (root only)
#   /home/ubuntu/phoss-smp/smp-config-sql/         production SMP certificate and settings
# What is fetched at start-up with the server's own AWS identity (ethicfin-prod-ec2-role):
#   the portal release named below (checked against its SHA-256) from the private release bucket
#   the portal settings from the Parameter Store entry /ethicfin/prod/portal/env (encrypted)
#
# RELEASING A NEW VERSION TO PRODUCTION = a new launch template version with a new PORTAL_RELEASE /
# PORTAL_SHA256 or GATEWAY_IMAGE below, then an instance refresh. Nothing reaches production by a
# push to git alone.
exec > /var/log/user-data.log 2>&1
echo "$(date) - User Data script (PRODUCTION) starting..."

REGION=ap-south-1
ECR=843780049323.dkr.ecr.ap-south-1.amazonaws.com
# The gateway version is fixed by its digest: the build that passed the FTA C5 tests (pushed 6 Dec 2026)
GATEWAY_IMAGE=$ECR/ethicfin/phase4-peppol@sha256:049ce284eb66a1c56171b926fe8184da7cc5ee302898994413e99fbe49ccde35
GATEWAY_FALLBACK_IMAGE=phase4-peppol:latest
GATEWAY_ENV_FILE=/home/ubuntu/certs/gateway.env

# Portal release: a packed copy of one commit of ef-api-central with its production dependencies
RELEASE_BUCKET=ethicfin-prod-releases-0947246e
PORTAL_RELEASE=ef-api-central-2051567.tar.gz
PORTAL_SHA256=b32e649a62d7f2bfad29072a3ab717703621bf29019232eb2953bf1184922f23
PORTAL_SETTINGS=/ethicfin/prod/portal/env
PORTAL_DIR=/var/www/einvoicing

# Gateway settings that differ from the defaults inside the image (Java system properties).
# - peppol.stage=prod and the two production truststores: live Peppol network
# - phase4.endpoint.address / smp.url: the public production addresses
# - phase4.webhook.url: received documents are handed to the portal on this same server (port 8888)
# - peppol.ae.tdd.receiver: the tax authority participant that receives the Tax Data Document
#   (set to the value the Peppol testbed names for a production-certificate run; replace with
#   the FTA's production ID before the production trial)
# - phase4.incoming.dump: true only while the testbed suites are run, as proof of what was exchanged
TDD_RECEIVER="0242:000006-MLS.3001"
INCOMING_DUMP=true
GATEWAY_OPTS="-Dpeppol.stage=prod \
-Dorg.apache.wss4j.crypto.merlin.truststore.file=truststore/2025/ap-prod-truststore.p12 \
-Dsmpclient.truststore.path=truststore/2025/smp-prod-truststore.p12 \
-Dphase4.endpoint.address=https://as4-prod.ethicfin.com/as4 \
-Dsmp.url=https://smp-prod.ethicfin.com \
-Dphase4.webhook.url=http://172.17.0.1:8888/peppol/webhook \
-Dpeppol.ae.tdd.receiver=$TDD_RECEIVER \
-Dphase4.incoming.dump=$INCOMING_DUMP"

# The AWS CLI is needed for the release, the settings and the image registry
if ! command -v aws >/dev/null 2>&1; then
  echo "$(date) - installing AWS CLI"
  snap install aws-cli --classic || echo "$(date) - ERROR: AWS CLI install failed"
fi
export PATH=$PATH:/snap/bin

# ── 1. Portal (ef-api-central) ──────────────────────────────────────────────
# Runs the database updates and reports the real result. "spark migrate" ends with exit code 0
# even when an update failed, so the text it prints is checked as well.
run_migrations() {
  local out rc=0
  out=$(sudo -u www-data php8.2 spark migrate --all 2>&1) || rc=$?
  echo "$out"
  if [ $rc -ne 0 ]; then return 1; fi
  if echo "$out" | grep -q 'Migration failed'; then return 1; fi
  if echo "$out" | grep -q 'Migrations complete\.'; then return 0; fi
  return 1
}
(
  set -e
  [ -s $GATEWAY_ENV_FILE ] || { echo "$GATEWAY_ENV_FILE is missing: not a production server image"; exit 1; }
  aws s3 cp "s3://$RELEASE_BUCKET/portal/$PORTAL_RELEASE" /tmp/portal.tgz --region $REGION --only-show-errors
  echo "$PORTAL_SHA256  /tmp/portal.tgz" | sha256sum -c -
  rm -rf $PORTAL_DIR
  mkdir -p $PORTAL_DIR
  tar -xzf /tmp/portal.tgz -C $PORTAL_DIR
  rm -f /tmp/portal.tgz
  cd $PORTAL_DIR
  mkdir -p writable/cache writable/logs writable/session writable/uploads writable/debugbar uploads/avatars uploads/brand-logos
  chown -R root:root $PORTAL_DIR
  chown -R www-data:www-data writable uploads
  chmod -R 775 writable uploads

  # Settings: the stored text plus two values that exist only on this server
  umask 077
  aws ssm get-parameter --region $REGION --name $PORTAL_SETTINGS --with-decryption \
    --query Parameter.Value --output text > .env.new
  grep -q '^database.default.database = ef_api_central_prod$' .env.new
  export GW_TOKEN="$(grep '^PHASE4_API_REQUIREDTOKEN=' $GATEWAY_ENV_FILE | cut -d= -f2-)"
  export KS_PASS="$(grep '^ORG_APACHE_WSS4J_CRYPTO_MERLIN_KEYSTORE_PASSWORD=' $GATEWAY_ENV_FILE | cut -d= -f2-)"
  [ -n "$GW_TOKEN" ]
  # The Access Point certificate (public part) that the portal publishes in the SMP for a new participant
  P12=/home/ubuntu/certs/AP_Certificate_pkcs12.p12
  export AP_CERT="$( (openssl pkcs12 -in $P12 -nokeys -clcerts -passin env:KS_PASS 2>/dev/null \
                   || openssl pkcs12 -legacy -in $P12 -nokeys -clcerts -passin env:KS_PASS 2>/dev/null) \
                   | openssl x509 -outform DER 2>/dev/null | base64 -w0)"
  [ ${#AP_CERT} -gt 1000 ] || echo "$(date) - ERROR: the Access Point certificate could not be read; ftax.apCertBase64 is empty"
  awk '{ gsub(/@@GATEWAY_TOKEN@@/, ENVIRON["GW_TOKEN"]); gsub(/@@AP_CERT_BASE64@@/, ENVIRON["AP_CERT"]); print }' .env.new > .env
  rm -f .env.new
  unset GW_TOKEN KS_PASS AP_CERT
  chown root:www-data .env
  chmod 640 .env

  systemctl enable php8.2-fpm
  systemctl restart php8.2-fpm
  # The production database was created as a structure-only copy of the tested database, so there
  # is normally nothing to do here; a later release may bring new migrations
  run_migrations || exit 1
)
# (the block above is not part of an "&&" list on purpose: only then does "set -e" stop it at the first error)
if [ $? -eq 0 ]; then
  PORTAL_OK=yes
  echo "$(date) - portal ready: release $PORTAL_RELEASE"
else
  PORTAL_OK=no
  echo "$(date) - ERROR: portal set-up failed"
fi

# ── 1a. No default administrator password in production ─────────────────────
# Older portal releases create, on an empty database, an administrator with a password that is
# written in their source. That password must never work in production: any account that still
# has it gets a random password that nobody knows. The check reads the password from the release
# itself; a release without one (the fault is fixed there) has nothing to check.
cat > /root/disable-default-admin.php <<'PHP'
<?php
$env = [];
foreach (file('/var/www/einvoicing/.env') as $line) {
    if (preg_match('/^\s*([A-Za-z0-9_.]+)\s*=\s*(.*?)\s*$/', $line, $m)) { $env[$m[1]] = trim($m[2], "'\""); }
}
$db = mysqli_init();
$db->ssl_set(null, null, '/var/www/einvoicing/app/Config/certs/aws-rds-ca-bundle.pem', null, null);
$db->real_connect($env['database.default.hostname'], $env['database.default.username'], $env['database.default.password'],
                  $env['database.default.database'], 3306, null, MYSQLI_CLIENT_SSL);
$src = (string) @file_get_contents('/var/www/einvoicing/app/Database/Migrations/2026-08-09-000011_CreateUsersTable.php');
if (! preg_match("/password_hash\\('([^']+)'/", $src, $pw)) { echo "this release has no default password in its source: nothing to check\n"; exit(0); }
$rows = $db->query("SELECT id, password_hash FROM tbl_users")->fetch_all(MYSQLI_ASSOC);
$n = 0;
foreach ($rows as $r) {
    if (password_verify($pw[1], $r['password_hash'])) {
        $new = password_hash(bin2hex(random_bytes(32)), PASSWORD_BCRYPT);
        $st = $db->prepare("UPDATE tbl_users SET password_hash = ?, force_password_change = 1 WHERE id = ?");
        $st->bind_param('si', $new, $r['id']);
        $st->execute();
        $n++;
    }
}
echo "accounts checked: " . count($rows) . ", default password disabled on: $n\n";
PHP
php8.2 /root/disable-default-admin.php || echo "$(date) - ERROR: the default administrator check could not run"

# ── 1b. Invoice job queue worker - every minute as www-data ─────────────────
cat > /etc/cron.d/einvoicing-queue <<'CRON'
# Invoice job queue worker (async Peppol submission) - runs every minute as www-data
* * * * * www-data cd /var/www/einvoicing && /usr/bin/php8.2 spark queue:process --timeout=25 >> /var/www/einvoicing/writable/logs/queue.log 2>&1
CRON
chown root:root /etc/cron.d/einvoicing-queue
chmod 644 /etc/cron.d/einvoicing-queue

# A portal whose set-up failed must not receive visitors and must not process the queue.
# With PHP stopped, nginx answers 502 on the portal port, the load balancer's health check fails,
# the replacement of servers stops, and the servers that were running before keep serving.
if [ "$PORTAL_OK" != "yes" ]; then
  systemctl disable --now php8.2-fpm
  rm -f /etc/cron.d/einvoicing-queue
  echo "$(date) - portal is switched OFF on this server (PHP stopped, no queue worker)"
fi

# ── 2. HTTPS between the load balancer and this server ──────────────────────
# A new private key and certificate are created on every new server; nothing is shared between
# servers or stored in the server image. Only the load balancer may reach these ports (firewall).
TLS_DIR=/etc/nginx/internal-tls
(
  set -e
  mkdir -p $TLS_DIR
  chmod 700 $TLS_DIR
  openssl req -x509 -newkey rsa:2048 -nodes -days 397 \
    -keyout $TLS_DIR/server.key -out $TLS_DIR/server.crt \
    -subj "/O=Ethicfin/CN=$(hostname)" \
    -addext "subjectAltName=DNS:app.ethicfin.com,DNS:as4-prod.ethicfin.com,DNS:smp-prod.ethicfin.com"
  chmod 600 $TLS_DIR/server.key

  # Every site from the server image is removed: only the entry points below are served
  rm -f /etc/nginx/sites-enabled/*
  cat > /etc/nginx/sites-available/internal-tls-prod <<'NGINX'
# Written by the server startup script (deploy/ec2-user-data-prod.sh in the phase4 repository).
# HTTPS entry points for the load balancer. Do not edit on the server; change the script.

# Portal and API
server {
    listen 8442 ssl;
    server_name _;

    ssl_certificate     /etc/nginx/internal-tls/server.crt;
    ssl_certificate_key /etc/nginx/internal-tls/server.key;
    ssl_protocols       TLSv1.2 TLSv1.3;
    ssl_ciphers         HIGH:!aNULL:!MD5;
    ssl_session_cache   shared:internal_tls:10m;

    root /var/www/einvoicing;
    index index.php index.html;

    location ~* ^/(app|system|tests|vendor|writable)/ { deny all; }
    location ~* ^/(composer\.(json|lock)|spark|preload\.php|RELEASE|.*\.(md|yaml))$ { deny all; }
    location ~ /\. { deny all; }

    location / {
        try_files $uri $uri/ /index.php?$uri&$args;
    }

    location ~ \.php$ {
        include snippets/fastcgi-php.conf;
        fastcgi_pass unix:/var/run/php/php8.2-fpm.sock;
        fastcgi_param SCRIPT_FILENAME $document_root$fastcgi_script_name;
        include fastcgi_params;
        fastcgi_param HTTP_X_FORWARDED_PROTO $http_x_forwarded_proto;
    }
}

# Webhook listener: only the gateway container on this server may call it (not reachable from outside)
server {
    listen 8888;
    server_name _;
    allow 127.0.0.1;
    allow 172.17.0.0/16;
    deny all;

    root /var/www/einvoicing;
    index index.php index.html;

    location / {
        try_files $uri $uri/ /index.php?$uri&$args;
    }

    location ~ \.php$ {
        include snippets/fastcgi-php.conf;
        fastcgi_pass unix:/var/run/php/php8.2-fpm.sock;
        fastcgi_param SCRIPT_FILENAME $document_root$fastcgi_script_name;
        include fastcgi_params;
    }
}

# AS4 gateway: no size limit and no buffering of the request
server {
    listen 8443 ssl;
    server_name _;

    ssl_certificate     /etc/nginx/internal-tls/server.crt;
    ssl_certificate_key /etc/nginx/internal-tls/server.key;
    ssl_protocols       TLSv1.2 TLSv1.3;
    ssl_ciphers         HIGH:!aNULL:!MD5;
    ssl_session_cache   shared:internal_tls:10m;

    client_max_body_size 0;

    location / {
        proxy_pass http://127.0.0.1:8080;
        proxy_http_version 1.1;
        proxy_set_header Connection "";
        proxy_set_header Host $http_host;
        proxy_request_buffering off;
        proxy_connect_timeout 10s;
        proxy_send_timeout 300s;
        proxy_read_timeout 300s;
    }
}

# SMP
server {
    listen 8444 ssl;
    server_name _;

    ssl_certificate     /etc/nginx/internal-tls/server.crt;
    ssl_certificate_key /etc/nginx/internal-tls/server.key;
    ssl_protocols       TLSv1.2 TLSv1.3;
    ssl_ciphers         HIGH:!aNULL:!MD5;
    ssl_session_cache   shared:internal_tls:10m;

    client_max_body_size 10m;

    location / {
        proxy_pass http://127.0.0.1:8090;
        proxy_http_version 1.1;
        proxy_set_header Connection "";
        proxy_set_header Host $http_host;
        proxy_connect_timeout 10s;
        proxy_read_timeout 60s;
    }
}
NGINX
  ln -sf /etc/nginx/sites-available/internal-tls-prod /etc/nginx/sites-enabled/internal-tls-prod
  nginx -t
  systemctl reload nginx
) && echo "$(date) - HTTPS entry points ready (8442 portal, 8443 AS4, 8444 SMP)" \
  || echo "$(date) - ERROR: HTTPS entry points could not be set up"

# ── 3. AS4 gateway (phase4-peppol) ──────────────────────────────────────────
run_gateway() {   # $1 = image
  docker stop phase4-peppol 2>/dev/null || true
  docker rm phase4-peppol 2>/dev/null || true
  docker run -d --name phase4-peppol --restart unless-stopped \
    --log-opt max-size=50m --log-opt max-file=5 \
    -p 127.0.0.1:8080:8080 \
    -v /home/ubuntu/data:/data/as4 \
    -v /home/ubuntu/certs:/certs:ro \
    --env-file $GATEWAY_ENV_FILE \
    -e CATALINA_OPTS="$GATEWAY_OPTS" \
    "$1"
}
gateway_healthy() {   # waits up to 4 minutes for HTTP 200 on the load balancer's health check path
  for i in $(seq 1 48); do
    [ "$(curl -s -o /dev/null -m 4 -w '%{http_code}' http://localhost:8080/)" = "200" ] && return 0
    sleep 5
  done
  return 1
}

if [ ! -s $GATEWAY_ENV_FILE ]; then
  echo "$(date) - ERROR: $GATEWAY_ENV_FILE is missing: this is not a production server image. The gateway is NOT started."
else
  if aws ecr get-login-password --region $REGION | docker login --username AWS --password-stdin $ECR \
     && docker pull $GATEWAY_IMAGE; then
    echo "$(date) - starting gateway image $(docker image inspect $GATEWAY_IMAGE --format '{{.Id}} built {{.Created}}')"
    run_gateway $GATEWAY_IMAGE
    if gateway_healthy; then
      echo "$(date) - gateway is healthy on the new image"
    else
      echo "$(date) - ERROR: new gateway image did not become healthy; last log lines:"
      docker logs --tail 40 phase4-peppol 2>&1
      echo "$(date) - falling back to $GATEWAY_FALLBACK_IMAGE"
      run_gateway $GATEWAY_FALLBACK_IMAGE
    fi
  else
    echo "$(date) - ERROR: could not pull $GATEWAY_IMAGE; starting the image already on this server"
    run_gateway $GATEWAY_FALLBACK_IMAGE
  fi
fi

# ── 4. SMP (phoss-smp, SQL edition) - image and settings are on the server ──
(cd /home/ubuntu/phoss-smp && docker compose up -d) || echo "$(date) - ERROR: SMP start failed"

echo "$(date) - User Data script (PRODUCTION) complete!"
