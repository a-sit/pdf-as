# [PDF-AS](https://technology.a-sit.at/en/pdf-as/)

PDF-AS is a multi-component solution for creating PAdES PDF signatures. It consists of three components:
- The PDF-AS Library implements the processing of PDF documents for and creation of PAdES signatures.
- PDF-AS Web builds on the PDF-AS Library to offer both a simple user-facing web interface and highly flexible integration for other web services.
- PDF-AS CLI allows the PDF-AS Library to be operated from the command line.

PDF-AS can be integrated into other software requiring PAdES-compliant signature creation.
For example, it also powers [PDF-Over](https://github.com/a-sit/PDF-Over) in the context of the Austrian eGovernment.

For the full documentation of PDF-AS, see [🇦🇹 the documentation](https://github.com/a-sit/pdf-as/tree/development/doc).

## Maven publication

Publish PDF-AS Web to the Maven repositories configured in `build.gradle` with:

```sh
./gradlew :pdf-as-web:publish
```

The publication includes the executable WAR produced by `bootWar`, the library JAR,
and the sources JAR. Publishing builds the WAR automatically. Maven consumers can
request it as `at.gv.egiz.pdfas:pdf-as-web:<version>@war` in Gradle or with
`<type>war</type>` in Maven.

Configure repository URLs and any required credentials for your deployment
environment. All publishing tasks for the `myLibrary` publication include the WAR.

### External Tomcat deployment

Deploying the published WAR to an external Apache Tomcat is the standard deployment
process. Use Tomcat 11 (Servlet 6.1) and Java 17 or newer with Spring Boot 4.1.
Tomcat 9 and 10 do not meet the Servlet 6.1 requirement.

Copy the WAR to `$CATALINA_BASE/webapps/pdf-as-web.war` and configure
`-Dpdf-as-web.conf=/absolute/path/to/pdf-as-web.properties` in `CATALINA_OPTS`.
The properties file must point `pdfas.dir` to the PDF-AS configuration directory.
The published `bootWar` uses the standard WAR layout and initializes Spring through
`SpringBootServletInitializer`; no separate plain WAR is required.

- Inquiries and bug reports are accepted via the [issue tracker](https://github.com/a-sit/pdf-as/issues), or directed to [software@egiz.gv.at](mailto:software@egiz.gv.at).
