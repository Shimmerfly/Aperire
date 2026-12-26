## Summary

<!-- Briefly describe what this PR changes and why. -->

## Type of Change

- [ ] Bug fix (`fix`)
- [ ] New feature (`feat`)
- [ ] Refactor / performance improvement (`refactor` / `perf`)
- [ ] Documentation / build / CI (`docs` / `chore` / `ci`)

## Verification

- [ ] `./scripts/gradlew-serial.sh compileAllDebugKotlin` (Kotlin compilation across all modules)
- [ ] Static checks (`./scripts/gradlew-serial.sh detektDiff` locally, or `detekt` / `lintDebug` verified in CI—`lintDebug` runs on `main` and nightly CI)
- [ ] `./scripts/gradlew-serial.sh testAllUnit` or targeted `./scripts/gradlew-serial.sh :<module>:<testTask> --tests "*<Name>*"` (pure JVM `:core:domain:test` runs locally)
- [ ] `bun run --cwd web-reader typecheck` and `bun test --cwd web-reader` (if `web-reader/` was modified)
- [ ] `bun run --cwd extensions typecheck` and `bun test --cwd extensions` (if `extensions/` was modified)
- [ ] User-facing strings synced across `values/`, `values-zh-rCN/`, `values-zh-rTW/`, and `values-ja/` (if UI copy changed)

## Related Issues

<!-- e.g. Closes #123 -->
