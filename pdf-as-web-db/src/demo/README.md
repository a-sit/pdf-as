# PDF-AS cluster demo

Demonstrates shared sessions and asynchronous A-Trust signing across two PDF-AS
Web instances behind Nginx, backed by one MariaDB database. Olive and mauve pages
identify the serving instance. Only Nginx exposes a host port.

## Requirements

- Java 17 or newer.
- Docker with Compose v2 and a running Docker engine.
- Internet access for dependencies, container images, and A-Trust's reference environment.
- `cloudflared` on `PATH` when using the Cloudflare launcher.

## Run

Run Gradle commands from the repository root. In PowerShell, use
`.\gradlew.bat` instead of `./gradlew`.

**With Cloudflare:**

```sh
./gradlew :pdf-as-web-db:runDemoDeployment
```

Starts the four containers and a temporary HTTPS tunnel, prints the public URL
when ready, and follows logs. Keep the terminal open while using the demo.

**Without Cloudflare:**

```sh
./gradlew :pdf-as-web-db:prepareDemoDeployment
cd pdf-as-web-db/build/demo-deployment
export PDFAS_PUBLIC_URL=https://pdfas.example.org/pdf-as-web
docker compose up --build -d --wait
```

In PowerShell, use
`$env:PDFAS_PUBLIC_URL='https://pdfas.example.org/pdf-as-web'` instead of the `export` line.
The Gradle task only assembles the deployment. Supply your own HTTPS reverse
proxy or tunnel forwarding `/pdf-as-web/` to `http://127.0.0.1:8080/pdf-as-web/`.

## Gotchas

- The public HTTPS URL must be reachable by both your browser and A-Trust.
  `PDFAS_PUBLIC_URL` must end in `/pdf-as-web`, without a trailing slash, query,
  or fragment. The local HTTP listener assumes HTTPS termination upstream.
- Port 8080 must be free. Set `PDFAS_PORT` to use another local port and adjust
  your reverse proxy accordingly.
- The Cloudflare launcher waits up to 15 minutes for public DNS and HTTPS
  readiness. Set `PDFAS_PUBLIC_URL_TIMEOUT_SECONDS` to change this timeout.
- Ctrl+C in the Cloudflare launcher removes the containers and database volume.
  Each run starts fresh. For a manually started deployment, use
  `docker compose down -v` from the generated directory to remove it and its data.
- Signing uses A-Trust's reference environment. Choose a PDF and select **Handy**;
  use phone number `SP-4444474922` and signature password `8378pc5avg552p`.
  The deployment uses hardcoded demo credentials and is intended for testing.
