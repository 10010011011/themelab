import hashlib
import struct
import sys


def signer_fingerprint(path):
    d = open(path, 'rb').read()
    eocd = d.rfind(b'PK\x05\x06')
    cd = struct.unpack('<I', d[eocd + 16:eocd + 20])[0]
    assert d[cd - 16:cd] == b'APK Sig Block 42', 'APK has no signing block'
    size = struct.unpack('<Q', d[cd - 24:cd - 16])[0]
    pos, end, pairs = cd - size - 8 + 8, cd - 24, {}
    while pos < end:
        n = struct.unpack('<Q', d[pos:pos + 8])[0]
        pairs[struct.unpack('<I', d[pos + 8:pos + 12])[0]] = d[pos + 12:pos + 8 + n]
        pos += 8 + n
    for sid in (0xf05368c0, 0x7109871a):
        if sid in pairs:
            v = pairs[sid]
            sd_len = struct.unpack('<I', v[8:12])[0]
            sd = v[12:12 + sd_len]
            q = 4 + struct.unpack('<I', sd[:4])[0] + 4
            cl = struct.unpack('<I', sd[q:q + 4])[0]
            return hashlib.sha256(sd[q + 4:q + 4 + cl]).hexdigest().upper()
    raise SystemExit('no v2/v3 signature found')


if __name__ == '__main__':
    fp = signer_fingerprint(sys.argv[1])
    got = ':'.join(fp[i:i + 2] for i in range(0, 64, 2))
    print('APK signer SHA-256:', got)
    if got != sys.argv[2].upper():
        raise SystemExit('SIGNER MISMATCH, expected ' + sys.argv[2])
    print('signer matches the stable key')
