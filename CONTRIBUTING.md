# Contributing

Thanks for helping improve this project.

## Before opening a pull request

- Read the README and the relevant documentation.
- For a non-trivial change, open an issue first so the scope can be agreed.
- Keep the change focused and preserve existing user data and compatibility.
- Do not commit secrets, generated credentials, private data, or build artifacts.
- Check the license and attribution requirements for third-party code, datasets, fonts, icons, and other assets.

## Local checks

For Wanki:

```bash
./gradlew test
```

For ai-scheduler:

```bash
npm ci
npm test
npx tsc --noEmit
npm run build
```

## Pull requests

Explain the user-facing problem, the chosen solution, and the checks you ran. Include a regression test when practical. Keep commits and reviewable changes small.
