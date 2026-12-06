#!/usr/bin/env bash
# Checks a branch name against the CommerceX convention: <type>/<description>
# (docs/standards/git-and-ci-standards.md, section 1).
#
# Usage: .github/scripts/check-branch-name.sh <branch-name>
# Exit code 0 when valid, 1 when invalid (every broken rule is printed).

set -uo pipefail

readonly MAX_LENGTH=64
readonly TYPES='feature|bugfix|hotfix|refactor|test|docs|chore'

if [ "$#" -ne 1 ]; then
    echo "Usage: $0 <branch-name>" >&2
    exit 2
fi

branch="$1"
errors=()

if [ "${#branch}" -gt "$MAX_LENGTH" ]; then
    errors+=("is ${#branch} characters long; the maximum is $MAX_LENGTH (including the '/')")
fi

if [[ "$branch" != */* ]]; then
    errors+=("has no '/': expected <type>/<description>")
else
    type="${branch%%/*}"
    description="${branch#*/}"

    if ! [[ "$type" =~ ^($TYPES)$ ]]; then
        errors+=("type '$type' is not allowed; use one of: ${TYPES//|/, }")
    fi

    if [ -z "$description" ]; then
        errors+=("description is empty")
    else
        [[ "$description" == */* ]] && errors+=("description contains '/': only one '/' (after the type) is allowed")
        [[ "$description" =~ [A-Z] ]] && errors+=("description contains uppercase letters")
        [[ "$description" == *" "* ]] && errors+=("description contains spaces")
        [[ "$description" == *_* ]] && errors+=("description contains underscores")
        [[ "$description" == *--* ]] && errors+=("description contains consecutive hyphens")
        [[ "$description" == -* || "$description" == *- ]] && errors+=("description starts or ends with a hyphen")
        if [[ "$description" =~ [^a-zA-Z0-9\ _/-] ]]; then
            errors+=("description contains characters other than lowercase letters, numbers and hyphens")
        fi
    fi
fi

if [ "${#errors[@]}" -gt 0 ]; then
    echo "Invalid branch name '$branch':"
    printf '  - %s\n' "${errors[@]}"
    echo "Expected <type>/<description>, e.g. feature/add-user, bugfix/fix-validation, docs/update-readme."
    exit 1
fi

echo "Branch name '$branch' is valid."
