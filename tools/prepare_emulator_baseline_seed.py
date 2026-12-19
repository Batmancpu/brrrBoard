#!/usr/bin/env python3
"""Generate the historical test seed from its own rules and verified public corpus."""
import importlib.util
from pathlib import Path
import re
import sys
import prepare_brrpersonal as current

root = Path("gesture-baseline")
source = root / "tools/prepare_brrpersonal.py"
revision = re.search(r'^PHINC_REVISION = "([0-9a-f]{40})"$', source.read_text(), re.M)
if not revision or revision[1] != current.PHINC_REVISION:
    raise SystemExit("Historical corpus revision differs; independent reviewed generation required")
spec = importlib.util.spec_from_file_location("historical_seed", source)
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)
# The current downloader authenticates the pinned historical source bytes.
module.download_csv = current.download_csv
assets = root / "app/src/main/assets"
sys.argv = [str(source), str(assets / "brrPersonal.tsv"), str(assets / "brrPersonal_rules.tsv"),
            str(assets / "brrPersonal_social.tsv"), str(assets / "brrPersonal_english_valid_only.tsv")]
module.main()
