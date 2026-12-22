#!/bin/sh
set -eu

test_dir=$(mktemp -d)
cleanup() {
  find "$test_dir" -type f -delete
  find "$test_dir" -depth -type d -empty -delete
}
trap cleanup EXIT

openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj '/CN=test-ca' \
  -keyout "$test_dir/key.pem" -out "$test_dir/ca.pem" >/dev/null 2>&1
ca_base64=$(base64 < "$test_dir/ca.pem" | tr -d '\n')
mkdir "$test_dir/tmp"
export TMPDIR="$test_dir/tmp"

url=$(MYSQL_VERIFY_CA=true MYSQL_CA_CERT_BASE64="$ca_base64" \
  SPRING_DATASOURCE_URL='jdbc:mysql://db.example:3306/commerce' \
  sh ./docker-entrypoint.sh sh -c '
    [ -z "${MYSQL_CA_CERT_BASE64+x}" ]
    printf "%s" "$SPRING_DATASOURCE_URL"
  ')

case "$url" in
  'jdbc:mysql://db.example:3306/commerce?sslMode=VERIFY_CA&trustCertificateKeyStoreUrl=file:'*'&trustCertificateKeyStoreType=PKCS12&trustCertificateKeyStorePassword=changeit&fallbackToSystemTrustStore=false') ;;
  *) echo "Unexpected JDBC URL: $url" >&2; exit 1 ;;
esac
store=${url#*trustCertificateKeyStoreUrl=file:}
store=${store%%&*}
keytool -list -keystore "$store" -storetype PKCS12 -storepass changeit -alias mysql-ca >/dev/null

if MYSQL_VERIFY_CA=true SPRING_DATASOURCE_URL='jdbc:mysql://db.example/commerce' \
  sh ./docker-entrypoint.sh true >/dev/null 2>&1; then
  echo "Missing CA was accepted" >&2
  exit 1
fi
if MYSQL_VERIFY_CA=true MYSQL_CA_CERT_BASE64="$ca_base64" \
  SPRING_DATASOURCE_URL='jdbc:mysql://db.example/commerce?sslMode=DISABLED' \
  sh ./docker-entrypoint.sh true >/dev/null 2>&1; then
  echo "JDBC URL with conflicting parameters was accepted" >&2
  exit 1
fi
if MYSQL_VERIFY_CA=true MYSQL_CA_CERT_BASE64=invalid \
  SPRING_DATASOURCE_URL='jdbc:mysql://db.example/commerce' \
  sh ./docker-entrypoint.sh true >/dev/null 2>&1; then
  echo "Invalid CA was accepted" >&2
  exit 1
fi

url=$(SPRING_DATASOURCE_URL='jdbc:mysql://db.example/commerce?useSSL=false' \
  sh ./docker-entrypoint.sh sh -c 'printf "%s" "$SPRING_DATASOURCE_URL"')
[ "$url" = 'jdbc:mysql://db.example/commerce?useSSL=false' ]
echo "Docker entrypoint tests passed"
