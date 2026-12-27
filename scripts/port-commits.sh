#!/usr/bin/env bash
# Port one commit or a range of commits onto local mc/* branches using temporary worktrees.
# See docs/MULTI_VERSION.md for the branch map, propagation workflow, and release rules.
#
# Usage: scripts/port-commits.sh [--dry-run] [--verify "<cmd>"] <commit|A..B> [target-branch...]
#
# The script never pushes, never resets branches, never force-updates branch refs,
# and never rewrites history. It uses `git cherry-pick -x`, so ported commits keep
# their single-line subject plus the standard "(cherry picked from commit <sha>)"
# provenance trailer (the accepted exception to the single-line-body convention).

set -euo pipefail

usage() {
    cat <<'EOF'
Usage: scripts/port-commits.sh [--dry-run] [--verify "<cmd>"] <commit|A..B> [target-branch...]

Port one commit or an oldest-first range A..B onto local branches. Commits already
present on a target (ancestor, -x provenance trailer, or patch-id equivalent) are
skipped, so rerunning after a partial port or conflict is safe.

Arguments:
  <commit|A..B>      A single commit (root commits are fine) or a two-dot range A..B.
                     Merge commits and three-dot ranges A...B are rejected.
  target-branch...   Local branch names to update. main, the currently checked-out
                     branch, and any branch checked out in a worktree are rejected
                     up front. Omit targets to auto-select local mc/* branches other
                     than the current branch.

Options:
  --dry-run          Print resolved commits, targets, skipped commits, and planned
                     "git cherry-pick -x <sha>" actions without changing anything.
  --verify "<cmd>"   After picks succeed on a target, run the command with bash in
                     that target's temporary worktree; a nonzero exit fails the run.
  -h, --help         Show this help and exit.

Exit codes:
  0  all targets updated/verified or already up to date
  1  conflict or verification failure (worktree and temp parent are left in place)
  2  usage or precondition error (nothing changed)
EOF
}

die() {
    exit_code="$1"
    shift
    printf 'error: %s\n' "$*" >&2
    exit "$exit_code"
}

# Shell-quote a value for copy-pasteable instructions.
q() {
    printf '%q' "$1"
}

# Parse options and positional arguments before touching the repository.
spec=""
has_verify=0
verify_cmd=""
dry_run=0
target_args=()

while [ "$#" -gt 0 ]; do
    case "$1" in
        -h|--help)
            usage
            exit 0
            ;;
        --dry-run)
            dry_run=1
            shift
            ;;
        --verify)
            if [ "$#" -lt 2 ]; then
                die 2 "--verify requires a command argument"
            fi
            verify_cmd="$2"
            has_verify=1
            shift 2
            ;;
        --verify=*)
            verify_cmd="${1#--verify=}"
            has_verify=1
            shift
            ;;
        --)
            shift
            break
            ;;
        -*)
            die 2 "unknown option: $1 (use --help)"
            ;;
        *)
            break
            ;;
    esac
done

if [ "$#" -lt 1 ]; then
    printf 'error: missing <commit|A..B> argument\n\n' >&2
    usage >&2
    exit 2
fi

spec="$1"
shift
while [ "$#" -gt 0 ]; do
    target_args+=("$1")
    shift
done

if [ "$has_verify" -eq 1 ] && [ -z "$verify_cmd" ]; then
    die 2 "--verify command must not be empty"
fi

case "$spec" in
    "")
        die 2 "commit or range must not be empty"
        ;;
    -*)
        die 2 "invalid commit or range '$spec': must not start with '-' (put options before the spec)"
        ;;
esac

root=$(git rev-parse --show-toplevel 2>/dev/null) || die 2 "not inside a git repository"
if [ -z "$root" ]; then
    die 2 "not inside a git working tree"
fi

current_branch=$(git -C "$root" symbolic-ref --quiet --short HEAD || true)
if [ -z "$current_branch" ]; then
    die 2 "detached HEAD is not supported; check out a local branch (normally main) and rerun"
fi

# Resolve a ref to a full commit SHA without leaking Git errors for bad input.
resolve_commit() {
    local ref="$1"
    local resolved
    case "$ref" in
        ""|-*)
            return 1
            ;;
    esac
    resolved=$(git -C "$root" rev-parse --verify --quiet "${ref}^{commit}" 2>/dev/null) || return 1
    if [ -z "$resolved" ]; then
        return 1
    fi
    printf '%s\n' "$resolved"
}

# Resolve the commit or range into oldest-first full commit SHAs.
commits=()
case "$spec" in
    *...*)
        die 2 "three-dot ranges are not supported: $spec (use A..B)"
        ;;
    ..*|*..)
        die 2 "invalid range '$spec' (expected A..B with a start and end)"
        ;;
    *..*)
        start_ref="${spec%%..*}"
        end_ref="${spec#*..}"
        case "$end_ref" in
            *..*)
                die 2 "invalid range '$spec' (expected a single A..B range)"
                ;;
        esac
        if [ -z "$start_ref" ] || [ -z "$end_ref" ]; then
            die 2 "invalid range '$spec' (expected A..B with a start and end)"
        fi
        case "$start_ref" in
            -*) die 2 "invalid range end/start in '$spec'" ;;
        esac
        case "$end_ref" in
            -*) die 2 "invalid range end/start in '$spec'" ;;
        esac
        start_full=$(resolve_commit "$start_ref") || die 2 "invalid range start '$start_ref' in '$spec'"
        end_full=$(resolve_commit "$end_ref") || die 2 "invalid range end '$end_ref' in '$spec'"

        merge_list=$(git -C "$root" rev-list --merges "$start_full..$end_full") || die 2 "could not resolve range '$spec'"
        if [ -n "$merge_list" ]; then
            printf 'error: refusing to port range containing merge commit(s): %s\n' "$spec" >&2
            while IFS= read -r merge_sha; do
                if [ -n "$merge_sha" ]; then
                    merge_desc=$(git -C "$root" log -1 --format='%h %s' "$merge_sha" 2>/dev/null || true)
                    printf '  %s\n' "$merge_desc" >&2
                fi
            done <<EOF
$merge_list
EOF
            exit 2
        fi

        commit_list=$(git -C "$root" rev-list --reverse "$start_full..$end_full") || die 2 "could not resolve range '$spec'"
        if [ -z "$commit_list" ]; then
            die 2 "range contains no commits: $spec"
        fi
        while IFS= read -r commit_sha; do
            if [ -n "$commit_sha" ]; then
                commits+=("$commit_sha")
            fi
        done <<EOF
$commit_list
EOF
        if [ "${#commits[@]}" -eq 0 ]; then
            die 2 "range contains no commits: $spec"
        fi
        ;;
    *)
        single_full=$(resolve_commit "$spec") || die 2 "invalid commit or ref: $spec"
        parents_line=$(git -C "$root" rev-list --parents -n 1 "$single_full") || die 2 "could not inspect commit: $spec"
        parent_fields=$(printf '%s\n' "$parents_line" | awk '{print NF}')
        if [ "${parent_fields:-0}" -gt 2 ]; then
            single_desc=$(git -C "$root" log -1 --format='%h %s' "$single_full" 2>/dev/null || true)
            die 2 "refusing to port merge commit: $single_desc"
        fi
        commits+=("$single_full")
        ;;
esac

printf 'Resolved commit(s) (%s):\n' "${#commits[@]}"
for commit_sha in "${commits[@]}"; do
    commit_desc=$(git -C "$root" log -1 --format='%h %s' "$commit_sha")
    printf '  %s\n' "$commit_desc"
done

# Snapshot worktrees so every target can be validated up front, before any mutation.
worktree_listing=$(git -C "$root" worktree list --porcelain) || die 2 "could not list git worktrees"

# Print the worktree path where a local branch is checked out, if any.
find_branch_worktree() {
    local want="$1"
    local path=""
    local line
    local ref
    while IFS= read -r line; do
        case "$line" in
            'worktree '*)
                path=${line#'worktree '}
                ;;
            'branch '*)
                ref=${line#'branch '}
                if [ "$ref" = "refs/heads/$want" ]; then
                    printf '%s\n' "$path"
                    return 0
                fi
                ;;
        esac
    done <<EOF
$worktree_listing
EOF
    return 1
}

targets=()

validate_and_add_target() {
    local target="$1"
    local existing
    local wt_path

    case "$target" in
        "")
            die 2 "target branch name must not be empty"
            ;;
        -*)
            die 2 "invalid target branch '$target' (must be a local branch name)"
            ;;
        main)
            die 2 "refusing to target 'main': only mc/* branches may be updated"
            ;;
    esac

    if ! git -C "$root" show-ref --verify --quiet "refs/heads/$target"; then
        die 2 "target branch does not exist locally: $target"
    fi

    if [ "$target" = "$current_branch" ]; then
        wt_path=$(find_branch_worktree "$target" || true)
        die 2 "refusing to target currently checked-out branch '$target' (worktree: ${wt_path:-$root})"
    fi

    if wt_path=$(find_branch_worktree "$target"); then
        die 2 "refusing to target branch '$target': already checked out in worktree $wt_path"
    fi

    if [ "${#targets[@]}" -gt 0 ]; then
        for existing in "${targets[@]}"; do
            if [ "$existing" = "$target" ]; then
                return 0
            fi
        done
    fi
    targets+=("$target")
}

if [ "${#target_args[@]}" -gt 0 ]; then
    for target_arg in "${target_args[@]}"; do
        validate_and_add_target "$target_arg"
    done
else
    auto_branches=$(git -C "$root" for-each-ref --format='%(refname:short)' 'refs/heads/mc/' | sort) || die 2 "could not list local mc/* branches"
    if [ -z "$auto_branches" ]; then
        die 2 "no target branches given and no local mc/* branches exist"
    fi
    while IFS= read -r auto_branch; do
        if [ -z "$auto_branch" ]; then
            continue
        fi
        if [ "$auto_branch" = "$current_branch" ]; then
            continue
        fi
        validate_and_add_target "$auto_branch"
    done <<EOF
$auto_branches
EOF
    if [ "${#targets[@]}" -eq 0 ]; then
        die 2 "no eligible mc/* target branches (current branch '$current_branch' excluded)"
    fi
fi

printf 'Target branch(es) (%s):' "${#targets[@]}"
for target in "${targets[@]}"; do
    printf ' %s' "$target"
done
printf '\n'

# Return 0 if a source commit is already represented on target:
#   1. source is an ancestor of target, or
#   2. target history has the -x provenance trailer for the source SHA, or
#   3. target has a patch-id equivalent commit according to git cherry.
skip_reason=""
is_applied() {
    local src="$1"
    local target="$2"
    local log_bodies
    local cherry_lines

    skip_reason=""

    if git -C "$root" merge-base --is-ancestor "$src" "refs/heads/$target" 2>/dev/null; then
        skip_reason="ancestor of $target"
        return 0
    fi

    log_bodies=$(git -C "$root" log --format=%B "refs/heads/$target" 2>/dev/null || true)
    if printf '%s\n' "$log_bodies" | grep -F -- "(cherry picked from commit $src)" >/dev/null 2>&1; then
        skip_reason="already on $target via -x provenance trailer"
        return 0
    fi

    cherry_lines=$(git -C "$root" cherry "refs/heads/$target" "$src" 2>/dev/null || true)
    if printf '%s\n' "$cherry_lines" | grep -Fx -- "- $src" >/dev/null 2>&1; then
        skip_reason="patch-id equivalent already on $target"
        return 0
    fi

    return 1
}

# Trap cleans up only unexpected/early failures; conflict and verify failures set
# keep_worktree=1 before exiting so the worktree stays intact for resolution.
active_wt=""
active_tmp=""
keep_worktree=0

cleanup_on_exit() {
    cleanup_rc=$?
    trap - EXIT
    if [ "$keep_worktree" -eq 0 ] && [ -n "$active_wt" ]; then
        git -C "$root" worktree remove --force "$active_wt" >/dev/null 2>&1 || true
        if [ -n "$active_tmp" ] && [ -d "$active_tmp" ]; then
            rm -rf "$active_tmp" >/dev/null 2>&1 || true
        fi
    fi
    exit "$cleanup_rc"
}

trap cleanup_on_exit EXIT

print_branch_state() {
    local target="$1"
    local old_sha="$2"
    local wt="$3"
    local tmp="$4"
    local new_sha

    new_sha=$(git -C "$root" rev-parse "refs/heads/$target" 2>/dev/null || printf '%s' "$old_sha")
    printf '  target branch: %s\n' "$target"
    printf '  branch SHA before: %s\n' "$old_sha"
    printf '  branch SHA now:    %s\n' "$new_sha"
    printf '  worktree path: %s\n' "$wt"
    printf '  temp parent:   %s\n' "$tmp"
    printf '  commits now on %s since start:\n' "$target"
    if [ "$old_sha" = "$new_sha" ]; then
        printf '    (none)\n'
    else
        git -C "$root" log --oneline "$old_sha..$new_sha" | sed 's/^/    /' || true
    fi
}

print_conflicted_files() {
    local wt="$1"
    local conflicted="$2"
    printf '  conflicted files:\n'
    if [ -n "$conflicted" ]; then
        while IFS= read -r conflicted_file; do
            if [ -n "$conflicted_file" ]; then
                printf '    %s\n' "$conflicted_file"
            fi
        done <<EOF
$conflicted
EOF
    else
        printf '    (none reported)\n'
    fi
}

for target in "${targets[@]}"; do
    old_sha=$(git -C "$root" rev-parse "refs/heads/$target") || die 1 "could not resolve target branch: $target"
    printf '\n==> %s (%s)\n' "$target" "$(git -C "$root" rev-parse --short "$old_sha" 2>/dev/null || printf '%s' "$old_sha")"

    pending=()
    for commit_sha in "${commits[@]}"; do
        commit_desc=$(git -C "$root" log -1 --format='%h %s' "$commit_sha")
        if is_applied "$commit_sha" "$target"; then
            printf '  skip %s (%s)\n' "$commit_desc" "$skip_reason"
        else
            pending+=("$commit_sha")
        fi
    done

    if [ "${#pending[@]}" -eq 0 ]; then
        printf '  nothing to port; %s already has all resolved commits\n' "$target"
        continue
    fi

    if [ "$dry_run" -eq 1 ]; then
        for commit_sha in "${pending[@]}"; do
            commit_desc=$(git -C "$root" log -1 --format='%h %s' "$commit_sha")
            printf '  [dry-run] git cherry-pick -x %s  # %s\n' "$commit_sha" "$commit_desc"
        done
        if [ "$has_verify" -eq 1 ]; then
            printf '  [dry-run] verify in worktree: bash -c %s\n' "$(q "$verify_cmd")"
        fi
        continue
    fi

    tmp=$(mktemp -d "${TMPDIR:-/tmp}/command-r-port.XXXXXX") || die 1 "could not create temporary directory"
    wt="$tmp/wt"
    if ! git -C "$root" worktree add --quiet "$wt" "$target"; then
        git -C "$root" worktree remove --force "$wt" >/dev/null 2>&1 || true
        rm -rf "$tmp"
        die 1 "failed to create temporary worktree for target: $target"
    fi
    active_tmp="$tmp"
    active_wt="$wt"

    picked_any=0
    for commit_sha in "${pending[@]}"; do
        commit_desc=$(git -C "$root" log -1 --format='%h %s' "$commit_sha")
        if is_applied "$commit_sha" "$target"; then
            printf '  skip %s (%s)\n' "$commit_desc" "$skip_reason"
            continue
        fi

        printf '  cherry-pick -x %s  (%s)\n' "$(git -C "$root" rev-parse --short "$commit_sha" 2>/dev/null || printf '%s' "$commit_sha")" "$commit_desc"
        if ! git -C "$wt" cherry-pick -x "$commit_sha"; then
            keep_worktree=1
            conflicted=$(git -C "$wt" diff --name-only --diff-filter=U 2>/dev/null || true)
            failed_desc=$(git -C "$root" log -1 --format='%H %s' "$commit_sha" 2>/dev/null || printf '%s' "$commit_sha")
            q_wt=$(q "$wt")
            q_tmp=$(q "$tmp")
            q_root=$(q "$root")
            printf '\nerror: cherry-pick failed on target %s\n' "$target" >&2
            printf '  source commit: %s\n' "$failed_desc" >&2
            print_branch_state "$target" "$old_sha" "$wt" "$tmp" >&2
            print_conflicted_files "$wt" "$conflicted" >&2
            printf '\nNext steps (worktree and temp parent were left in place; fail-fast, remaining targets not started):\n' >&2
            printf '  cd %s\n' "$q_wt" >&2
            printf '  # resolve the conflicted files listed above, then stage each resolved file:\n' >&2
            if [ -n "$conflicted" ]; then
                while IFS= read -r conflicted_file; do
                    if [ -n "$conflicted_file" ]; then
                        printf '  git add %s\n' "$(q "$conflicted_file")" >&2
                    fi
                done <<EOF
$conflicted
EOF
            else
                printf '  git add <resolved-files>\n' >&2
            fi
            printf '  git cherry-pick --continue --no-edit\n' >&2
            printf '  git -C %s worktree remove --force %s\n' "$q_root" "$q_wt" >&2
            printf '  rm -rf %s\n' "$q_tmp" >&2
            printf '  # then rerun scripts/port-commits.sh; already-ported commits are skipped automatically\n' >&2
            printf '\nTo abort this target instead:\n' >&2
            printf '  git -C %s cherry-pick --abort\n' "$q_wt" >&2
            printf '  git -C %s worktree remove --force %s\n' "$q_root" "$q_wt" >&2
            printf '  rm -rf %s\n' "$q_tmp" >&2
            exit 1
        fi
        picked_any=1
    done

    if [ "$has_verify" -eq 1 ]; then
        printf '  verify: %s\n' "$verify_cmd"
        verify_rc=0
        (cd "$wt" && bash -c "$verify_cmd") || verify_rc=$?
        if [ "$verify_rc" -ne 0 ]; then
            keep_worktree=1
            conflicted=$(git -C "$wt" diff --name-only --diff-filter=U 2>/dev/null || true)
            cherry_pick_in_progress=0
            if git -C "$wt" rev-parse -q --verify CHERRY_PICK_HEAD >/dev/null 2>&1; then
                cherry_pick_in_progress=1
            fi
            q_wt=$(q "$wt")
            q_tmp=$(q "$tmp")
            q_root=$(q "$root")
            q_verify=$(q "$verify_cmd")
            printf '\nerror: verification failed on target %s (verify exit code: %s)\n' "$target" "$verify_rc" >&2
            printf '  verify command: %s\n' "$verify_cmd" >&2
            print_branch_state "$target" "$old_sha" "$wt" "$tmp" >&2
            print_conflicted_files "$wt" "$conflicted" >&2
            printf '\nNext steps (worktree and temp parent were left in place; fail-fast, remaining targets not started):\n' >&2
            printf '  cd %s\n' "$q_wt" >&2
            printf '  # inspect/fix the failure and rerun the verify command: bash -c %s\n' "$q_verify" >&2
            if [ "$cherry_pick_in_progress" -eq 1 ]; then
                printf '  # a cherry-pick is in progress; resolve conflicts listed above, then:\n' >&2
                if [ -n "$conflicted" ]; then
                    while IFS= read -r conflicted_file; do
                        if [ -n "$conflicted_file" ]; then
                            printf '  git add %s\n' "$(q "$conflicted_file")" >&2
                        fi
                    done <<EOF
$conflicted
EOF
                else
                    printf '  git add <resolved-files>\n' >&2
                fi
                printf '  git cherry-pick --continue --no-edit\n' >&2
            else
                printf '  # no cherry-pick is in progress; committed picks remain on %s\n' "$target" >&2
                printf '  # if a cherry-pick is in progress, resolve and then:\n' >&2
                printf '  #   git add <resolved-files>\n' >&2
                printf '  #   git cherry-pick --continue --no-edit\n' >&2
            fi
            printf '  git -C %s worktree remove --force %s\n' "$q_root" "$q_wt" >&2
            printf '  rm -rf %s\n' "$q_tmp" >&2
            printf '  # then rerun scripts/port-commits.sh; already-ported commits are skipped automatically\n' >&2
            exit 1
        fi
        printf '  verify passed\n'
    fi

    if ! git -C "$root" worktree remove --force "$wt"; then
        keep_worktree=1
        printf '\nerror: could not remove temporary worktree %s\n' "$wt" >&2
        printf '  clean it up manually: git -C %s worktree remove --force %s && rm -rf %s\n' "$(q "$root")" "$(q "$wt")" "$(q "$tmp")" >&2
        exit 1
    fi
    active_wt=""
    active_tmp=""
    rm -rf "$tmp"

    new_sha=$(git -C "$root" rev-parse "refs/heads/$target") || die 1 "could not resolve target branch after port: $target"
    printf '  updated %s: %s -> %s\n' "$target" "$old_sha" "$new_sha"
    if [ "$old_sha" = "$new_sha" ]; then
        printf '    (no new commits)\n'
    else
        git -C "$root" log --oneline "$old_sha..$new_sha" | sed 's/^/    /' || true
    fi
done

if [ "$dry_run" -eq 1 ]; then
    printf '\nDry run complete; no worktrees created and no refs changed.\n'
else
    printf '\nDone; local branches updated (nothing pushed).\n'
fi
