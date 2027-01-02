# One database and role per service, as in the local compose setup. Safe to run again.
set -eu
for s in user product inventory order orchestrator payment shipping notification; do
  pw=$(printenv "PW_$s")
  psql -v ON_ERROR_STOP=1 <<SQL
SELECT 'CREATE ROLE ${s}_svc LOGIN' WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = '${s}_svc') \gexec
ALTER ROLE ${s}_svc PASSWORD '${pw}';
GRANT ${s}_svc TO CURRENT_USER;
SELECT 'CREATE DATABASE ${s}_db OWNER ${s}_svc' WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = '${s}_db') \gexec
REVOKE ALL ON DATABASE ${s}_db FROM PUBLIC;
SQL
done
echo "databases ready"
