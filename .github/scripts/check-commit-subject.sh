#!/usr/bin/env bash
# Checks a commit subject or pull request title against the CommerceX Conventional Commits
# convention: <type>(<scope>): <Description>  (docs/standards/git-and-ci-standards.md, section 2).
#
# Usage: .github/scripts/check-commit-subject.sh "<subject>"
# Only the first line is checked (the subject); a commit body is ignored.
# Exit code 0 when valid, 1 when invalid (every broken rule is printed).

set -uo pipefail

readonly MAX_LENGTH=256
readonly TYPES='feat|fix|refactor|test|docs|chore|build|ci|perf|revert'
readonly SCOPE='[a-z0-9._-]+'

if [ "$#" -ne 1 ]; then
    echo "Usage: $0 \"<subject>\"" >&2
    exit 2
fi

subject="${1%%$'\n'*}"
subject="${subject%$'\r'}"
errors=()

if [ "${#subject}" -gt "$MAX_LENGTH" ]; then
    errors+=("is ${#subject} characters long; the maximum is $MAX_LENGTH")
fi

if [[ "$subject" =~ ^([a-zA-Z]+)(\(([^\)]*)\))?(!)?:\ (.*)$ ]]; then
    type="${BASH_REMATCH[1]}"
    has_scope="${BASH_REMATCH[2]}"
    scope="${BASH_REMATCH[3]}"
    description="${BASH_REMATCH[5]}"

    if ! [[ "$type" =~ ^($TYPES)$ ]]; then
        errors+=("type '$type' is not allowed; use one of: ${TYPES//|/, }")
    fi
    if [ -z "$has_scope" ] || [ -z "$scope" ]; then
        errors+=("scope is missing: write <type>(<scope>): ..., e.g. feat(user): ...")
    elif ! [[ "$scope" =~ ^$SCOPE$ ]]; then
        errors+=("scope '$scope' may only contain lowercase letters, numbers, '.', '_' and '-'")
    fi
    if [ -z "${description// /}" ]; then
        errors+=("description after ': ' is empty")
    elif ! [[ "$description" =~ ^[A-Z] ]]; then
        errors+=("description must start with an uppercase letter right after ': ' (found '${description:0:1}')")
    fi
else
    errors+=("does not match <type>(<scope>): <Description> (note the space after ':')")
fi

if [ "${#errors[@]}" -gt 0 ]; then
    echo "Invalid subject '$subject':"
    printf '  - %s\n' "${errors[@]}"
    echo "Example: feat(user): Add user registration"
    exit 1
fi

echo "Subject '$subject' is valid."
