# Contributing

## Requirements

- Java 21
- Maven
- PowerNukkitX 3.0.8 or a compatible PNX 3.0.x development jar
- A test PNX server

## Development

```powershell
mvn -DskipTests clean package
```

Output:

```text
target/ReplayCraft-3.2.0.jar
```

## Pull Requests

- Keep changes focused and compatible with PNX plugin API `3.0.0`.
- Preserve GPLv3 attribution.
- Do not introduce Bedrock Script API dependencies into Java sources.
- Update `README.md` for commands, persistence, or PNX compatibility changes.
- Include server logs or a reproducible server setup for runtime fixes.
