# Multi-Version Branches

`main` is the latest Minecraft line. Older supported lines live on local
`mc/<minecraft-version>` branches. Shared fixes are propagated with
`scripts/port-commits.sh` (cherry-pick fan-out with temporary worktrees), not by
merging branches. There is no `mc/26.4` branch; create it only when freezing 26.4
for a newer line.

## Branch map

| Branch | Minecraft | Fabric API / Loader | NeoForge / Forge | Balm / Kuma | Gradle / Loom | `version` | Baseline / tag |
| --- | --- | --- | --- | --- | --- | --- | --- |
| `main` | `26.4` | `0.169.2+26.4` / `0.20.1` | `26.4.0.31-beta` / `66.0.6` (Forge module disabled) | `26.4.0.3` / `26.4.0.3` | `9.9.3` / `1.19-SNAPSHOT` | `1.0.5+26.4` | Latest/default; tag `1.0.4+26.4` is at `6490201`, main is past it; has 1.0.5 changes, client gametests, Modrinth publishing |
| `mc/26.1` | `26.1.2` | `0.151.0+26.1.2` / `0.19.3` | `26.1.2.75` / `64.0.8` | `26.1.2.6` / `26.1.2.2` | `9.4.1` / `1.14-SNAPSHOT` | `1.0.2` | `fab8fb4`, tag `1.0.2` (last 26.1 commit); `:forge` still included |
| `mc/26.2` | `26.2` | `0.152.1+26.2` / `0.19.3` | `26.2.0.8-beta` / `65.0.3` (Forge pending) | `26.2.0.8` / `26.2.0.1` (branch-only bump) | `9.4.1` / `1.14-SNAPSHOT` | `1.0.3+26.2` | `2051b95` (base 26.2 support), head `ae6f0c8`, untagged; no release tag yet; Forge/release-workflow cleanup still required |
| `mc/26.3` | `26.3` | `0.161.0+26.3` / `0.19.5` | `26.3.0.26-beta` / `66.0.6` (Forge module disabled) | `26.3.0.2` / `26.3.0.2` | `9.4.1` / `1.14-SNAPSHOT` | `1.0.3` | `b7a4813`, tag `1.0.3` (last 26.3 commit) |

All branches now carry the shared CI workflows, `MixinAuditTest`/`:fabric:mixinAudit`
wiring, `JAVA_25` mixin compatibility level, and the guarded Loom LWJGL
repository workaround in `fabric/build.gradle`. `mc/26.2` additionally carries the
Balm/Kuma bump above.

Which branch is this? Check `gradle/libs.versions.toml` (`minecraft`, `fabricApi`,
`neoForge`, `balm`, `kuma`), `gradle.properties` (`version`), and
`git log --oneline --decorate -5`.

## Commits and branches

- Use plain commits with a single-line subject (`type: summary`), no hand-written
  body. **Accepted exception:** `git cherry-pick -x` adds the standard
  `(cherry picked from commit <sha>)` provenance trailer on a second paragraph.
  Ported commits therefore have different SHAs than their source commit. When
  resolving a conflict, run `git cherry-pick --continue --no-edit` so resolution
  does not add an editor-written body.
- Do not create merge commits and do not merge `mc/*` into `main` or vice versa.
  Do not rewrite history, force-update shared branches, or move/delete tags as
  part of propagation.
- Ported commits are equivalent per branch, not identical SHAs. Resolve conflicts
  in the per-branch pick commit; do not rewrite the source branch.
- Docs and tooling (`scripts/`, `docs/`, `AGENTS.md`, `CONTRIBUTING.md`) live on
  `main` only. Do not cherry-pick docs/scripts commits onto `mc/*` branches.

## Porting commits

1. Commit on the primary branch. Latest-first features/fixes normally start on
   `main`; an old-version-only fix may start on the oldest affected `mc/*`
   branch. If a commit only applies to some versions, pass targets explicitly.
2. Dry-run from the `main` checkout first:

   ```
   scripts/port-commits.sh --dry-run <commit|A..B>
   ```

3. Run the port, optionally verifying each affected branch in its temporary
   worktree:

   ```
   scripts/port-commits.sh <commit|A..B> [target-branch...]
   scripts/port-commits.sh --verify './gradlew spotlessCheck :common:test' <commit|A..B> mc/26.1 mc/26.2 mc/26.3
   ```

   With no targets, the script auto-selects local `mc/*` branches except the
   current branch. Targets must be local branches; `main`, the current branch,
   and any branch checked out in any worktree are rejected up front (exit 2,
   nothing changed). Targets are deduplicated.
4. The script uses temporary worktrees and `git cherry-pick -x`, prints old/new
   branch SHAs and new commits, and cleans up temp worktrees on success. It
   never pushes, resets branches, force-updates refs, or touches tags. Commits
   already on a target are skipped using ancestry, the `-x` provenance trailer,
   or patch-id equivalence (`git cherry`), so reruns are safe after a partial
   port, conflict, or verify failure.
5. On conflict or `--verify` failure the script exits 1 fail-fast, does not
   reset picks, and leaves the worktree and temp parent in place. It prints the
   worktree/temp paths, conflicted files, branch SHAs, actual verify exit code,
   and copy-pasteable next steps: `cd <wt>`, resolve, `git add <files>`,
   `git cherry-pick --continue --no-edit`, `git -C <root> worktree remove
   --force <wt>`, `rm -rf <tmp>`, then rerun. To abort instead:
   `git -C <wt> cherry-pick --abort`, remove the worktree, delete the temp parent.
6. Verify affected branches, for example:

   ```
   ./gradlew spotlessCheck :common:test :fabric:build :neoforge:build
   ```

   Push manually later; the script never pushes.

Run the script from the main checkout. From another worktree invoke the main
checkout's absolute path, e.g. `/path/to/main/scripts/port-commits.sh ...`.
If you copy it with `git show main:scripts/port-commits.sh > /tmp/port-commits.sh`,
the executable bit is lost; run `bash /tmp/port-commits.sh ...`.

## Versions, tags, and releases

- `gradle.properties` `version` is the source of truth. Going forward use
  `X.Y.Z+<minecraft>` (for example `1.0.6+26.1`, `1.0.6+26.2`, `1.0.6+26.3`,
  `1.0.6+26.4`) so tags are unique across branches. Existing tags are immutable:
  `1.0.0`, `1.0.1`, `1.0.1-SNAPSHOT`, `1.0.2` (`fab8fb4`, 26.1), `1.0.3`
  (`b7a4813`, 26.3), `1.0.4+26.4` (`6490201`). The legacy `$FINAL_TAG` ref is
  ignored and left untouched. `mc/26.2` uses `1.0.3+26.2`, so it no longer
  collides with tag `1.0.2` (and is distinct from tag `1.0.3`); it remains
  untagged until released.
- Before releasing from a branch, bump `version` in a plain commit
  (`chore: bump version to X.Y.Z+26.x`) and add the matching `CHANGELOG.md`
  heading. The release workflow input `tag` must equal `gradle.properties`
  `version` (the keep-a-changelog query matches it; the heading is the tag
  without `-SNAPSHOT`). With `prerelease=true`, `FINAL_TAG` becomes
  `<tag>-SNAPSHOT` and artifacts are renamed accordingly. No tag is created,
  moved, or deleted by this workstream or the port script; the release workflow's
  GitHub Release step uses `FINAL_TAG`, so run it only from the correct branch
  once the version and CHANGELOG are ready.
- The release workflow builds the checked-out branch and expects artifacts for
  the modules listed in its historical copy: `main` builds fabric+neoforge and
  publishes to Modrinth on stable releases; `mc/26.1`'s historical workflow
  loops fabric/forge/neoforge (valid for 26.1); `mc/26.3`'s loops
  fabric/neoforge.
- **Do not run `release.yaml` from `mc/26.2` yet.** It is now at
  `version = 1.0.3+26.2` with a matching CHANGELOG heading, so it no longer
  collides with the `1.0.2` tag, but Forge is still included in
  `settings.gradle` and its release workflow still expects a Forge jar. Before
  any release from `mc/26.2`: remove/disable Forge from `settings.gradle` and
  align `release.yaml` with the 26.3 branch flow.
- Modrinth publishing (`058a51d`) is on `main` only. The `mc/*` branch release
  workflows do not publish to Modrinth; propagating/adapting that step to older
  lines is a follow-up.
- No release tag exists for `mc/26.2`.

## Known limitations and follow-ups

- **26.2 Forge pending:** `mc/26.1` and `mc/26.2` still `include('forge')` in
  `settings.gradle`. CI (`all-branches.yaml`, `pr.yaml`) only builds fabric and
  neoforge. Do not run bare `./gradlew build` on `mc/26.2` because it configures
  the pending Forge module; use targeted
  `./gradlew spotlessCheck :common:test :fabric:build :neoforge:build`.
  `mc/26.2`'s `release.yaml` still expects a Forge jar and will fail until
  updated. Version/CHANGELOG preparation is done (`1.0.3+26.2`); remaining
  blockers are Forge removal and `release.yaml` alignment. Follow-up: align
  `mc/26.2` Forge removal/release workflow with 26.3. No release tag exists yet.
- **26.2 compatibility fixes:** `mc/26.2` carries branch-only Balm `26.2.0.8`
  and Kuma `26.2.0.1` (the historical 26.1.2.x dependencies cannot load on 26.2).
  The Fabric Loom 1.14 workaround in `fabric/build.gradle` repoints Loom's
  `MavenCentralLWJGL` repository to `https://libraries.minecraft.net/` with
  Maven Central as fallback because MC 26.2's metadata triggers
  `forceLWJGLFromMavenCentral`. It is guarded by `findByName` and is a no-op on
  branches where Loom does not add that repository. It depends on Loom's
  internal repository name; remove it if Loom handles 26.2 metadata correctly or
  the old branch toolchain changes.
- **Not backported:** the 1.0.5 persistent history work (`FileHistoryManager`),
  related bug fixes, and the Fabric client gametests (`a8d099f`,
  `runClientGameTest` CI job) are `main`/26.4-only for now. Backporting them is
  a separate follow-up; expect conflicts in `FileHistoryManager`,
  `ChatComponentMixin`/command tests, and client-gametest APIs.
- **Modrinth follow-up:** adapt the main-only Modrinth publishing commit for
  older branch release workflows when publishing older lines.
- **Legacy `$FINAL_TAG`:** ignored; no tag cleanup is performed here.

## Freezing a new Minecraft line

When 26.5 arrives: create `git branch mc/26.4 <main-release-or-tip>` (only then,
no merge needed), upgrade `main` (`gradle/libs.versions.toml`, Gradle/Loom and
NeoForge versions, compatibility fixes) in plain commits, update the branch
table here, and propagate only shared fixes with the port script. Keep changes
on `main` and the new `mc/26.4` separate; delete/move no tags.

## Pushing and branch protection

Nothing is pushed by this workstream or by the script. To publish manually:

```
git push origin main mc/26.1 mc/26.2 mc/26.3
```

`main` must be pushed too because it contains the docs/script commits. Push
later feature/fix commits similarly when ready. If branch protection requiring
pull requests is enabled later, push a feature branch and open a PR instead of
pushing directly to protected branches. Recommended post-push settings: default
branch `main`; protect `main` and `mc/*`; block force pushes/deletions; require
linear history (no merge commits); require checks `Format and common tests`,
`Build (fabric)`, `Build (neoforge)` (on `main` also `Fabric client gametest`).
`CI on All Branches` is scheduled/manual and is not a PR check. The PR workflow
triggers on `main` and `mc/**`; the client-gametest job currently exists on
`main` only.
