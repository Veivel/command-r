## Development

Command R uses Balm API for its multi-platform capability: https://balm.twelveiterations.com/getting-started

## Build

Build:
```
./gradlew build
```

Build only for one platform:
```
./gradlew :fabric:build
```

## Multi-version branches

`main` is the latest Minecraft line (`26.4`); older lines are on local
`mc/26.1`, `mc/26.2`, and `mc/26.3` branches. Port shared commits with
`scripts/port-commits.sh` from the `main` checkout (dry-run first):

```
scripts/port-commits.sh --dry-run <commit|A..B>
scripts/port-commits.sh [--verify "<cmd>"] <commit|A..B> [target-branch...]
```

Use plain single-line commit subjects (`type: summary`) and no merge commits.
The accepted exception is `git cherry-pick -x`, which adds the standard
`(cherry picked from commit <sha>)` provenance trailer; resolve conflicts with
`git cherry-pick --continue --no-edit`. The script never pushes or rewrites
branches. See [`docs/MULTI_VERSION.md`](docs/MULTI_VERSION.md) for the branch
map, release/tag rules, `mc/26.2` limitations, and push/protection guidance.

## Tests

Run tests:
```
./gradlew test
```

Run tests with coverage:
```
./gradlew test jacocoTestReport
```
You'll find the coverage report in `common/build/reports/jacoco/test/html/index.html`.