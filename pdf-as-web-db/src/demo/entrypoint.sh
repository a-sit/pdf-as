#!/bin/sh
set -eu

validate_url() {
    # Keep values safe for Java properties and preserve the deployed context path.
    case "$2" in
        *[[:space:]]*) echo "$1 must not contain whitespace" >&2; exit 1 ;;
    esac
    if ! printf '%s\n' "$2" | LC_ALL=C grep -Eq '^https://([[:alnum:]][[:alnum:].-]*|\[[[:xdigit:]:]+\])(:[0-9]{1,5})?/pdf-as-web$'; then
        echo "$1 must be an absolute HTTPS URL ending in /pdf-as-web, without a trailing slash, query, or fragment" >&2
        exit 1
    fi
    authority=${2#https://}
    authority=${authority%%/*}
    case "$authority" in
        \[*\]) ;;
        *:*)
            port=${authority##*:}
            if [ "$port" -eq 0 ] || [ "$port" -gt 65535 ]; then
                echo "$1 contains an invalid port" >&2
                exit 1
            fi
            ;;
    esac
}

: "${PDFAS_PUBLIC_URL:?Set PDFAS_PUBLIC_URL to the external HTTPS application URL}"
validate_url PDFAS_PUBLIC_URL "$PDFAS_PUBLIC_URL"

case "${PDFAS_DEMO_INSTANCE:-}" in
    olive) background='#b3b85c' ;;
    mauve) background='#e0b0c5' ;;
    *) echo 'PDFAS_DEMO_INSTANCE must be olive or mauve' >&2; exit 1 ;;
esac

: "${CATALINA_HOME:?Set CATALINA_HOME}"
CATALINA_BASE=${CATALINA_BASE:-$CATALINA_HOME}
export CATALINA_BASE
demo_home=$(CDPATH= cd -- "$(dirname -- "$0")" && pwd)
web_config="$CATALINA_BASE/conf/pdf-as/pdf-as-web.properties"
cat "$demo_home/pdf-as-web.properties" > "$web_config"
printf '\npdfas.dir=%s\npublic.url=%s\n' \
    "$CATALINA_BASE/conf/pdf-as" "$PDFAS_PUBLIC_URL" >> "$web_config"

# shortcut: tint bundled JSP/HTML pages; use an application filter if rendering moves elsewhere.
# Inline CSS identifies the node that rendered the page, regardless of asset routing.
theme="<style id=\"pdfas-demo-theme\">html,body{min-height:100vh;background:$background!important;color:#19121f!important}body::before{content:'PDF-AS demo: $PDFAS_DEMO_INSTANCE';display:block;padding:1rem;font:700 1.2rem sans-serif}</style>"
find "$CATALINA_BASE/webapps/pdf-as-web" -type f \( -name '*.jsp' -o -name '*.html' \) \
    -exec sed -i "s|<style id=\"pdfas-demo-theme\">[^<]*</style>||g; s|</head>|$theme</head>|" {} +

CATALINA_OPTS="${CATALINA_OPTS:-} -Dpdf-as-web.conf=$web_config"
export CATALINA_OPTS
printf 'Starting PDF-AS %s: %s\n' "$PDFAS_DEMO_INSTANCE" "$PDFAS_PUBLIC_URL"
exec sh "$CATALINA_HOME/bin/catalina.sh" run
