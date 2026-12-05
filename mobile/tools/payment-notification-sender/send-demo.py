#!/usr/bin/env python3
"""Send two notification inputs; the service performs parsing and suggestion creation."""
import argparse
from datetime import datetime
from pathlib import Path
import re
import shlex
import shutil
import subprocess
import time

parser = argparse.ArgumentParser()
parser.add_argument('--adb', default=shutil.which('adb') or str(Path.home() / 'Library/Android/sdk/platform-tools/adb'))
parser.add_argument('--serial', default='emulator-5554')
args = parser.parse_args()
now = datetime.now()
merchant = '멜론 모바일 스트리밍클럽'
month_index = now.year * 12 + now.month - 1
for number, offset in enumerate((2, 1), 1):
    year, month = divmod(month_index - offset, 12)
    paid_date = f'{year:04d}-{month + 1:02d}-18'
    command = shlex.join(['am', 'broadcast', '--include-stopped-packages', '-a',
                         'com.aicontractmanager.paymenttest.POST_PAYMENT', '-n',
                         'com.aicontractmanager.paymenttest/.PaymentReceiver',
                         '--es', 'merchant', merchant, '--es', 'paid_date', paid_date,
                         '--ez', 'reset', 'true' if number == 1 else 'false'])
    result = subprocess.run([args.adb, '-s', args.serial, 'shell', command], check=True, capture_output=True, text=True)
    if not re.search(r'Broadcast completed: result=0(?:\D|$)', result.stdout):
        raise SystemExit(result.stdout + result.stderr)
    print(f'{number}번째 결제 알림 전송: {merchant} / {paid_date}', flush=True)
    if number == 1:
        time.sleep(12)
print('두 번째 결제 알림 도착 후 약 15초 뒤 서비스 등록 제안 배너를 확인하세요.', flush=True)
