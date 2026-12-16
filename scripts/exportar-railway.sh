#!/usr/bin/env bash
#
# Exporta a base de dados MySQL do Railway para um ficheiro .sql.gz, para a
# levar para outro servidor (VPS). Não altera nada no Railway: só lê.
#
# Uso:
#   MYSQL_PUBLIC_URL='mysql://root:SENHA@HOST:PORTA/railway' ./scripts/exportar-railway.sh
#   ./scripts/exportar-railway.sh            (pergunta o endereço)
#
# O MYSQL_PUBLIC_URL está no Railway: serviço MySQL -> Variables.
# Precisa do "mysqldump" do MySQL (pacote mysql-client) OU do Docker.
# O do MariaDB (ex.: XAMPP) não entra no MySQL 8/9 do Railway; com o Docker
# pode escolher-se a versão igual à do Railway: IMAGEM_MYSQL=mysql:9.4

set -euo pipefail

PASTA_DESTINO="${PASTA_DESTINO:-backups}"
IMAGEM_MYSQL="${IMAGEM_MYSQL:-mysql:8.4}"

erro() { echo "ERRO: $*" >&2; exit 1; }

# ---- 1. Endereço da base de dados ----
URL="${MYSQL_PUBLIC_URL:-}"
if [ -z "$URL" ]; then
    echo "Cole o MYSQL_PUBLIC_URL do Railway (serviço MySQL -> Variables)."
    echo "Formato: mysql://root:SENHA@HOST:PORTA/railway"
    read -r -s -p "MYSQL_PUBLIC_URL: " URL
    echo
fi
[ -n "$URL" ] || erro "endereço vazio."

# mysql://utilizador:senha@host:porta/base
padrao='^mysql://([^:]+):(.*)@([^:/@]+):([0-9]+)/([^?]+)'
[[ "$URL" =~ $padrao ]] || erro "o endereço não está no formato mysql://utilizador:senha@host:porta/base"
DB_USER="${BASH_REMATCH[1]}"
DB_PASS="${BASH_REMATCH[2]}"
DB_HOST="${BASH_REMATCH[3]}"
DB_PORT="${BASH_REMATCH[4]}"
DB_NAME="${BASH_REMATCH[5]}"

# ---- 2. Ferramenta: mysqldump local ou Docker ----
tem_docker() { command -v docker >/dev/null 2>&1; }
if command -v mysqldump >/dev/null 2>&1 && command -v mysql >/dev/null 2>&1; then
    MODO="local"
    if mysqldump --version 2>/dev/null | grep -qi mariadb; then
        if tem_docker; then
            MODO="docker"   # o cliente MariaDB não autentica no MySQL 8/9
        else
            echo "AVISO: o mysqldump instalado é do MariaDB (ex.: XAMPP) e pode não conseguir entrar no MySQL do Railway."
            echo "       Se falhar, corra este script na VPS (sudo apt install mysql-client) ou instale o Docker."
        fi
    fi
elif tem_docker; then
    MODO="docker"
else
    erro "não encontrei o mysqldump nem o Docker. Na VPS (Ubuntu): sudo apt install mysql-client"
fi

# A senha vai por variável de ambiente, para não aparecer na lista de processos.
correr() {
    local prog="$1"; shift
    if [ "$MODO" = "local" ]; then
        MYSQL_PWD="$DB_PASS" "$prog" "$@"
    else
        docker run --rm -i -e MYSQL_PWD="$DB_PASS" "$IMAGEM_MYSQL" "$prog" "$@"
    fi
}
LIGACAO=(-h "$DB_HOST" -P "$DB_PORT" -u "$DB_USER")

echo "A ligar a $DB_HOST:$DB_PORT (base \"$DB_NAME\") via $MODO..."
TABELAS=$(correr mysql "${LIGACAO[@]}" -N -B -e \
    "SELECT table_name FROM information_schema.tables WHERE table_schema='$DB_NAME' AND table_type='BASE TABLE' ORDER BY table_name") \
    || erro "não consegui ligar à base de dados. Confirme o endereço e a senha."
TABELAS=$(printf '%s\n' "$TABELAS" | tr -d '\r')   # o mysql do Windows acaba as linhas em \r\n
N_TABELAS=$(printf '%s\n' "$TABELAS" | grep -c . || true)
[ "$N_TABELAS" -gt 0 ] || erro "a base \"$DB_NAME\" não tem tabelas — endereço errado?"
echo "Encontradas $N_TABELAS tabelas."
VERSAO=$(correr mysql "${LIGACAO[@]}" -N -B -e "SELECT VERSION()" | tr -d '\r')
echo "Versão do MySQL no Railway: $VERSAO (use na VPS esta versão ou mais recente)."

# ---- 3. Exportar ----
mkdir -p "$PASTA_DESTINO"
FICHEIRO="$PASTA_DESTINO/gestao-adegas-$(date +%Y-%m-%d_%H%M).sql.gz"

OPCOES=(--single-transaction --quick --routines --triggers --events
        --no-tablespaces --default-character-set=utf8mb4 --hex-blob)
# Só o mysqldump do MySQL conhece esta opção (o do MariaDB não).
AJUDA=$(correr mysqldump --help 2>/dev/null || true)
if [[ "$AJUDA" == *--set-gtid-purged* ]]; then
    OPCOES+=(--set-gtid-purged=OFF)
fi

echo "A exportar para $FICHEIRO (pode demorar se houver muitos PDFs guardados)..."
correr mysqldump "${LIGACAO[@]}" "${OPCOES[@]}" "$DB_NAME" | gzip > "$FICHEIRO"

# ---- 4. Verificar ----
echo "A verificar o ficheiro..."
gzip -t "$FICHEIRO" || erro "o ficheiro ficou corrompido."
gunzip -c "$FICHEIRO" | tail -n 1 | grep -q "Dump completed" \
    || erro "a exportação não terminou bem (falta a linha final 'Dump completed')."

EM_FALTA=0
CRIADAS=$(gunzip -c "$FICHEIRO" | grep -oE '^CREATE TABLE `[^`]+`' | sed 's/CREATE TABLE `//; s/`$//' | sort)
while IFS= read -r t; do
    [ -z "$t" ] && continue
    if ! printf '%s\n' "$CRIADAS" | grep -qx "$t"; then
        echo "  FALTA a tabela: $t"; EM_FALTA=$((EM_FALTA + 1))
    fi
done <<< "$TABELAS"
[ "$EM_FALTA" -eq 0 ] || erro "faltam $EM_FALTA tabelas no ficheiro."

echo
echo "Linhas por tabela na origem (para comparar depois da importação):"
{
echo "# Origem: $DB_HOST:$DB_PORT/$DB_NAME · MySQL $VERSAO · $(date '+%Y-%m-%d %H:%M')"
while IFS= read -r t; do
    [ -z "$t" ] && continue
    n=$(correr mysql "${LIGACAO[@]}" -N -B -e "SELECT COUNT(*) FROM \`$DB_NAME\`.\`$t\`" | tr -d '\r')
    printf '  %-40s %s\n' "$t" "$n"
done <<< "$TABELAS"
} | tee "${FICHEIRO%.sql.gz}.contagens.txt"

echo
echo "OK — exportação completa: $FICHEIRO ($(du -h "$FICHEIRO" | cut -f1))"
echo "Contagens guardadas em: ${FICHEIRO%.sql.gz}.contagens.txt"
echo "Guarde uma cópia deste ficheiro fora do servidor antes de desligar o Railway."
