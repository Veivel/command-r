# Agent Guide

## Branch map

- `main` = default/latest development branch (`26.4`, `1.0.5+26.4`); docs and
  tooling live here.
- `mc/26.4` (`1.0.5+26.4`), `mc/26.3` (`b03a906`, `1.0.5+26.3`),
  `mc/26.2` (`ccaa1de`, `1.0.5+26.2`), `mc/26.1` (`570dcdc`, `1.0.5+26.1`) =
  release branches, one per Minecraft version. Run all releases from
  `mc/<version>`.
- All lines carry 1.0.5 history, Fabric client gametests, and Modrinth
  publishing, with Forge disabled (Fabric + NeoForge supported). Tags `1.0.2`
  (`fab8fb4`) and `1.0.3` (`b7a4813`) are historical baselines, not current
  branch heads.
- Docs and tooling live on `main` only; do not cherry-pick them onto `mc/*`. Do
  not edit `docs/`, recreate the deleted multi-version guide, or commit
  `.claude/`.

## Rules

- Commits: plain commits, single-line subject (`type: summary`), no hand-written
  body, no merge commits. Accepted exception: `git cherry-pick -x` appends
  `(cherry picked from commit <sha>)`; resolve with
  `git cherry-pick --continue --no-edit`.
- Never rewrite history, merge `mc/*` with `main`, force-update branches, move or
  delete tags, or touch the legacy `$FINAL_TAG` ref. Never push unless the user
  explicitly asks. Leave `main` checked out and the repo clean.
- Port shared commits with `scripts/port-commits.sh` from the `main` checkout:

  ```
  scripts/port-commits.sh --dry-run <commit|A..B>
  scripts/port-commits.sh [--verify "<cmd>"] <commit|A..B> [target-branch...]
  ```

  Auto-targets are local `mc/*` excluding the current branch; explicit targets
  are validated up front. `main`, the current branch, detached HEAD, and any
  branch checked out in another worktree are rejected (exit 2, nothing changed).
  The script never pushes/resets/force-updates and skips commits already applied
  (ancestor, `-x` trailer, or patch-id). From a branch worktree invoke the main
  checkout's absolute script path, or run `bash /tmp/port-commits.sh` after
  `git show main:scripts/port-commits.sh > /tmp/port-commits.sh`.
- Conflict/verify failure (exit 1) leaves the worktree and temp parent intact
  and prints paths, conflicted files, exit code, and next commands. Resolve in
  the printed worktree, `git add <files>`, `git cherry-pick --continue --no-edit`,
  `git -C <root> worktree remove --force <wt>`, remove the temp parent, then
  rerun. Do not auto-reset committed picks.
- Verify with `./gradlew spotlessCheck :common:test :fabric:build :neoforge:build`.
  `:fabric:build` runs `:fabric:mixinAudit`. Forge is disabled on every line; to
  re-enable it, add a `ForgePlatformHelper` service provider, a loader-suffixed
  Modrinth version number, `forge` in the release matrix, and runtime tests.
- Release workflow (`.github/workflows/release.yaml`, identical on all branches):
  `workflow_dispatch` `tag` must equal `gradle.properties` `version` and match a
  `## [<tag>]` CHANGELOG heading; `prerelease=true` stages `-SNAPSHOT` jars;
  stable runs per-loader `:modrinth` publishing (`versionNumber` = version with
  `+` -> `-`, plus `-<loader>`, project `m2o8ifAc`); build matrix is
  `[fabric, neoforge]`. Partial-publish caveat: if one loader publishes to
  Modrinth and a later step fails, rerunning may hit duplicate-version errors;
  finish or clean up that loader version before retrying. Keep only one `1.0.5`
  heading per CHANGELOG because keep-a-changelog matches semver ignoring
  `+build` metadata.
- Fabric client gametests compile locally (`:fabric:compileGametestJava`), but a
  runtime run needs Linux/xvfb CI. After pushing, dispatch `pr.yaml` on each
  `mc/*` branch and require the `fabric-client-gametest` job and its
  `All Command R client gametest assertions passed` sentinel to be green.
