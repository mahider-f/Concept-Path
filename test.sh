#!/bin/sh
set -eu
cd "$(dirname "$0")"
mvn -B clean test
