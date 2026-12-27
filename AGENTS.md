# Agent Guide

Read `docs/MULTI_VERSION.md` before touching branches, versions, tags, or releases.

## Branch map

- `main` = latest Minecraft (`26.4`), default branch, `1.0.5+26.4`; includes 1.0.5
  history changes, Fabric client gametests, Modrinth publishing.
- `mc/26.1` (`fab8fb4`, tag `1.0.2`), `mc/26.2` (`ae6f0c8`, version
  `1.0.3+26.2`, untagged), `mc/26.3` (`b7a4813`, tag `1.0.3`) = older lines. Do
  not create `mc/26.4` yet.
- Docs and tooling live on `main` only; do not cherry-pick them onto `mc/*`.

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
- Do not run bare `./gradlew build` or `release.yaml` on `mc/26.2` yet (Forge
  module pending; `release.yaml` still expects a Forge jar and needs cleanup
  before release; `mc/26.2` is at `1.0.3+26.2` and untagged). Verify with
  `./gradlew spotlessCheck :common:test :fabric:build :neoforge:build`.
- 1.0.5 persistent history/gametests and Modrinth publishing are main-only for
  now; see the follow-up/limitations section of `docs/MULTI_VERSION.md`.
