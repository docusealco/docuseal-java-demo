# DocuSeal E-signature Java Demo App

This is a small multi-tenant app that shows how to embed [DocuSeal](https://www.docuseal.com) document signing into your
own product. Organizers sign in to their account, create events and attach waivers and agreements. Attendees open
a shared link, register and sign the documents without leaving the app.

Event registration is just the example used here. If your product has customers with their own data and users
who need to sign documents, similar implementation details apply, whether it serves lending, insurance,
healthcare, real estate, HR, legal or any other industry.

This is a reference implementation, not a production service. Use it as a starting point for your own integration.

| Form builder inside the app | Signing on the registration page |
|---|---|
| ![Embedded form builder](docs/screenshots/builder.png) | ![Embedded signing form](docs/screenshots/signing.png) |

## How it works

1. Sign in with one of the demo accounts on the sign-in page, or create your own account.
2. Create an event and upload one or more PDFs, or reuse a document the account already has.
3. Mark the fields in the form builder. Changes are saved automatically.
4. Share the registration link.
5. An attendee opens the link, enters a name and an email, signs the document and downloads a signed copy.
6. The event page lists the attendees with their status: awaiting signature, opened or signed. For signed
   attendees the organizer can view the document in the app or download the PDF.

This multi-tenant app uses a single DocuSeal API key and a single DocuSeal user account. Access control between
tenants is implemented on the application side, while all documents created through the API and the embedded
builder and signing form are managed by that one DocuSeal account.

## Getting started

Requires JDK 25, Node.js 26+ (to build the single-page app) and PostgreSQL. The app has two parts:

- a JSON API on Spring Boot 4 (Spring MVC, Spring Security, Spring Session JDBC, Spring Data JPA, Flyway), in
  `src/`. DocuSeal has no Java SDK, so its REST API is called with Spring's `RestClient`;
- a React single-page app built with Vite, React Router and Tailwind CSS v4, in `client/`. The builder and the
  signing form are the [`@docuseal/react`](https://github.com/docusealco/docuseal-react) components.

The server serves the built single-page app next to the API, so everything runs on one port.

```sh
cp .env.example .env                           # fill in the database and the DocuSeal settings
createdb esignature_java_demo                  # Flyway creates the tables when the app starts
(cd client && npm ci && npm run build)         # builds the single-page app into client/dist
./gradlew bootRun --args='--demo.seed=true'    # http://localhost:8080
```

The Gradle build packages `client/dist` into the application as static content, so build the client before
`bootRun` or `build`; the jar from `./gradlew build` then runs on its own with `java -jar`.

`.env` is read by Spring Boot itself (`spring.config.import` in `application.properties`). Real environment
variables with the same names work too and take precedence, so `.env` is only a convenience for your machine.

`--demo.seed=true` (or `DEMO_SEED=true`) creates the three demo accounts at startup if they are missing. They are
listed on the sign-in page, all with the password `password`: `northside@example.com`, `lakeshore@example.com`
and `summit@example.com`. Without them the first visit opens the sign-up page.

The app needs the [webhook](#webhook) to work correctly: without it documents never change their status. On your machine that means running a tunnel.

Uploads are PDF files, up to 10 per request and 50 MB each (`PdfUploads.java` and `spring.servlet.multipart.*`).
The files are streamed to DocuSeal, not held in memory (`DocusealClient.java`). The body of every other request is
limited to 1 MB (`RequestBodyLimitFilter.java`).

The API is used only by the single-page app on the same origin, which sends no CSRF token, so Spring Security's
token check is turned off (`SecurityConfiguration.java`). What protects the session instead is its `SameSite=Lax`
cookie and `CrossSiteRequestFilter.java`, which refuses a `POST`, `PUT`, `PATCH` or `DELETE` that a browser sends
from another site (`Sec-Fetch-Site`, or `Origin` compared with the host of the request) with `403`. Behind a
reverse proxy the host comes from the `X-Forwarded-*` headers (`server.forward-headers-strategy=native`).
Everything under `/api` needs a signed-in account unless `SecurityConfiguration.java` lists it as public. Sessions
are stored in PostgreSQL by Spring Session.

To work on the single-page app itself, also run `API_URL=http://localhost:8080 npm run dev` in `client/`: the
Vite dev server proxies `/api` to that address. `API_URL` can also be set in `client/.env.local`.

`./gradlew build` compiles, checks the formatting (Spotless with google-java-format; `./gradlew spotlessApply`
fixes it) and runs the tests. The tests start their own PostgreSQL with Testcontainers, so they need Docker and
no local database; DocuSeal is replaced by a mock and the settings in `.env` are not used.

### Docker

```sh
docker build -t esignature-java-demo .
docker run --env-file .env -p 8080:8080 esignature-java-demo                      # applies the migrations, then starts
docker run --env-file .env -e DEMO_SEED=true -p 8080:8080 esignature-java-demo    # also creates the demo accounts
```

The image builds the single-page app and packages it into the application. `SPRING_DATASOURCE_URL` must be
reachable from inside the container, and `SERVER_PORT` in `.env` must match the published port.

## Configuration

| Variable | Description |
|---|---|
| `DOCUSEAL_API_KEY` | API key from the DocuSeal console. Used for API calls and to sign the embed tokens (JWT, HS256) on the server |
| `DOCUSEAL_USER_EMAIL` | Email of the DocuSeal user that owns the API key, sent as `user_email` in the builder token |
| `DOCUSEAL_HOST` | DocuSeal domain, see below. Default: `docuseal.com` |
| `DOCUSEAL_WEBHOOK_SECRET` | Optional. Value of the `X-Webhook-Secret` header sent with webhooks |
| `DOCUSEAL_WEBHOOK_HMAC_SECRET` | Optional. Signing secret (`whsec_...`) of the webhook, used to verify the `X-Docuseal-Signature` header |
| `SPRING_DATASOURCE_URL` | JDBC URL of the PostgreSQL database. Default: `jdbc:postgresql://localhost:5432/esignature_java_demo` |
| `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | Database user and password, when the database needs them |
| `SERVER_PORT` | Port the server listens on. Default: `8080` |
| `DEMO_SEED` | `true` creates the demo accounts at startup. Default: `false` |

| Environment | `DOCUSEAL_HOST` | API key |
|---|---|---|
| Global | `docuseal.com` | https://console.docuseal.com/api |
| EU | `docuseal.eu` | https://console.docuseal.eu/api |
| On-Premises | `docuseal.yourdomain.com` | `https://docuseal.yourdomain.com/settings/api` |

The API URL and the embed and form URLs are derived from `DOCUSEAL_HOST` (`DocusealProperties.java`). All
DocuSeal calls and the embed tokens are in `DocusealClient.java` and the webhook check in `WebhookVerifier.java`,
both in the `com.docuseal.esignature.docuseal` package; the webhook itself is received in
`document/WebhookController.java`.

### Webhook

The webhook is required: it is the only way the app learns that a signer opened, started, signed or declined a
document, or that it expired.

In the DocuSeal console add a webhook for the `form.viewed`, `form.started`, `form.completed`, `form.declined` and
`submission.expired` events with the URL `https://your-app.example.com/api/webhooks/docuseal`, then secure it under
**Security** with one or both of:

- **Secret**: a header with the key `X-Webhook-Secret` and the value of `DOCUSEAL_WEBHOOK_SECRET`.
- **HMAC**: copy the signing secret (`whsec_...`) into `DOCUSEAL_WEBHOOK_HMAC_SECRET`. The app then checks the
  `X-Docuseal-Signature` header (`<timestamp>.<HMAC-SHA256 of "<timestamp>.<raw body>">`) and rejects requests
  signed more than 5 minutes ago. See [Use webhooks](https://www.docuseal.com/resources/use-webhooks).

Each secret that is set is verified. Both are optional: webhooks only change records matched by the random
`external_id` the app assigns to each submitter, which isn't guessable, but setting a secret is still recommended.

## API

The single-page app talks to the server through one typed client, `client/src/api/client.ts`, built on
[`openapi-fetch`](https://openapi-ts.dev/openapi-fetch/). The request and response types are in
`client/src/api/schema.d.ts`; update them together with the server when an endpoint changes.

## Documentation

- [Embedded form builder](https://www.docuseal.com/docs/embedded/builder/react)
- [Embedded signing form](https://www.docuseal.com/docs/embedded/form/react)
- [API reference](https://www.docuseal.com/docs/api?lang=java)
- [All documentation](https://www.docuseal.com/docs)

## License

[MIT](LICENSE)
