# JCrawl

This repository contains both interfaces for JCrawl:

- `GUI/` -> JavaFX desktop app
- `TUI/` -> Terminal interface

## Prerequisites

- Java 17+
- Maven 3.9+

## Run GUI

From project root:

```bash
mvn -f GUI/pom.xml javafx:run
```

## Run TUI

From project root (uses packaged source in `TUI/src/jcrawl`):

```bash
javac -d OUTPUT/TUI/out TUI/src/jcrawl/*.java
java -cp OUTPUT/TUI/out jcrawl.JCrawl --help
```

Example crawl:

```bash
java -cp OUTPUT/TUI/out jcrawl.JCrawl https://example.com --max-depth 0 --threads 2 --delay 50
```

## Output location

By default, both interfaces write crawl output under `OUTPUT/`:

- GUI default: `OUTPUT/GUI/jcrawl-output`
- TUI default: `OUTPUT/TUI/jcrawl-output`
