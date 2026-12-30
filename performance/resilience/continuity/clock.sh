#!/bin/sh
set -eu

perl -MTime::HiRes=time -e 'printf "%.3f\n", time'
