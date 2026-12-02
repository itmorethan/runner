#!/usr/bin/env bash
set -euo pipefail

CG_ROOT="/sys/fs/cgroup"
ISOLATE_CG="${CG_ROOT}/isolate"

mkdir -p /var/lib/isolate /run/isolate/locks

if [ -f "${CG_ROOT}/cgroup.controllers" ]; then
    mkdir -p "${CG_ROOT}/init"
    while read -r pid || [ -n "${pid}" ]; do
        [ -n "${pid}" ] && echo "${pid}" > "${CG_ROOT}/init/cgroup.procs" 2>/dev/null || true
    done < "${CG_ROOT}/cgroup.procs"

    for ctrl in $(cat "${CG_ROOT}/cgroup.controllers"); do
        echo "+${ctrl}" > "${CG_ROOT}/cgroup.subtree_control" 2>/dev/null || true
    done

    mkdir -p "${ISOLATE_CG}"
    for ctrl in $(cat "${ISOLATE_CG}/cgroup.controllers"); do
        echo "+${ctrl}" > "${ISOLATE_CG}/cgroup.subtree_control" 2>/dev/null || true
    done
fi

exec "$@"
