#!/bin/sh
set -eu

if [ "${MYSQL_VERIFY_CA:-false}" = "true" ]; then
  : "${MYSQL_CA_CERT_BASE64:?MYSQL_CA_CERT_BASE64 is required when MYSQL_VERIFY_CA is enabled}"
  : "${SPRING_DATASOURCE_URL:?SPRING_DATASOURCE_URL is required when MYSQL_VERIFY_CA is enabled}"

  case "$SPRING_DATASOURCE_URL" in
    jdbc:mysql://*\?*|jdbc:mysql://*\#*)
      echo "SPRING_DATASOURCE_URL must not contain query parameters or a fragment when MYSQL_VERIFY_CA is enabled" >&2
      exit 1
      ;;
    jdbc:mysql://*) ;;
    *)
      echo "SPRING_DATASOURCE_URL must be a MySQL JDBC URL" >&2
      exit 1
      ;;
  esac

  umask 077
  trust_dir=$(mktemp -d)
  printf '%s' "$MYSQL_CA_CERT_BASE64" | base64 --decode > "$trust_dir/ca.pem"
  keytool -importcert -noprompt -alias mysql-ca -file "$trust_dir/ca.pem" \
    -keystore "$trust_dir/truststore.p12" -storetype PKCS12 -storepass changeit
  rm "$trust_dir/ca.pem"
  unset MYSQL_CA_CERT_BASE64

  SPRING_DATASOURCE_URL="${SPRING_DATASOURCE_URL}?sslMode=VERIFY_CA&trustCertificateKeyStoreUrl=file:${trust_dir}/truststore.p12&trustCertificateKeyStoreType=PKCS12&trustCertificateKeyStorePassword=changeit&fallbackToSystemTrustStore=false"
  export SPRING_DATASOURCE_URL
fi

exec "$@"
