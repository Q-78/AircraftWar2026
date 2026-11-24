#!/usr/bin/env python3
"""Check actual AWAudio records produced by test-device.sh, not audible speaker quality."""
import re
import sys
from pathlib import Path
text = Path(sys.argv[1]).read_text()
assert not re.search(r'FATAL EXCEPTION|AWAudio.*(?:error|failed)|AWTest.*FAILED', text)
segments = re.split(r'[^\n]*AWGame\s*: created difficulty=', text)[1:]
assert len(segments) >= 4
for index, segment in enumerate(segments[:4]):
    enabled = 'music=true' in segment.splitlines()[0]
    plays = re.findall(r'sound=(\w+) stream=(\d+)', segment)
    assert all(int(stream) > 0 for _, stream in plays), plays
    if enabled:
        for name in ('HIT', 'SUPPLY', 'BOMB', 'GAME_OVER'):
            assert name in [name for name, _ in plays], (index, name)
        assert sum(name == 'GAME_OVER' for name, _ in plays) == 1
        assert 'bgm start=0' in segment
        if index in (1, 2):
            pattern = r'event=BOSS_ENTER.*?bgm pause=0 position=(\d+).*?bgm start=1.*?event=BOSS_EXIT.*?bgm pause=1.*?bgm start=0 position=(\d+)'
            match = re.search(pattern, segment, re.S)
            assert match and abs(int(match[1]) - int(match[2])) < 250, 'BGM resume position (decoder clock tolerance 250 ms)'
    else:
        assert not plays and 'bgm start=' not in segment, 'muted session played audio'
    # Between onPause and onResume, neither BGM nor effects may start.
    for paused in re.findall(r'AWAudio\s*: paused(.*?)(?:AWAudio\s*: resume|$)', segment, re.S):
        assert 'bgm start=' not in paused and 'sound=' not in paused
print('PASS audio log: valid streams, mute, one game-over/session, BGM handoff/resume, background silence')
