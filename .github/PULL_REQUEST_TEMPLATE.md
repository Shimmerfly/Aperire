## Summary

<!-- Briefly describe what this PR changes and why. -->

## Type of Change

- [ ] Bug fix (`fix`)
- [ ] New feature (`feat`)
- [ ] Refactor / performance improvement (`refactor` / `perf`)
- [ ] Documentation / build / CI (`docs` / `chore` / `ci`)

## Verification

- [ ] `./gradlew compileAllDebugKotlin` (Kotlin compilation across all modules)
- [ ] `./gradlew detektDiff` / `./gradlew lintDebug` (static checks)
- [ ] `./gradlew testAllUnit` or targeted `./gradlew :<module>:<testTask> --tests "*<Name>*"`
- [ ] `bun run --cwd web-reader typecheck` and `bun test --cwd web-reader` (if `web-reader/` was modified)
- [ ] User-facing strings synced across `values/`, `values-zh-rCN/`, `values-zh-rTW/`, and `values-ja/` (if UI copy changed)

## Related Issues

<!-- e.g. Closes #123 -->
