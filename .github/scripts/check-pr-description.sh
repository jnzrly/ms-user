#!/usr/bin/env bash
# Checks that a pull request description is not empty
# (docs/standards/git-and-ci-standards.md, section 3).
#
# Usage: PR_BODY="<description>" .github/scripts/check-pr-description.sh
# HTML comments (the hints in .github/pull_request_template.md), headings, empty list
# items and whitespace do not count: an untouched template is treated as empty.
# Exit code 0 when valid, 1 when empty.

set -uo pipefail

body="${PR_BODY:-}"

# Remove carriage returns (GitHub sends CRLF), HTML comments (also multi-line), Markdown
# headings, empty list items ("-") and all whitespace.
content="$(printf '%s' "$body" | perl -0777 -pe 's/\r//g; s/<!--.*?-->//gs; s/^[ \t]*#+[^\n]*$//gm; s/^[ \t]*[-*+][ \t]*$//gm; s/\s+//g')"

if [ -z "$content" ]; then
    echo "The pull request description is empty."
    echo "Fill in the sections of the template: Summary, Changes, Testing, Related Issue."
    exit 1
fi

echo "The pull request description is filled in."
