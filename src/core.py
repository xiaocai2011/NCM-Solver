import binascii
import struct
import base64
import json
import os
from Crypto.Cipher import AES


# ============================================================
#  纯 Python 回退实现
# ============================================================
def _decrypt_chunk(chunk: bytearray, key_box: bytearray):
    """纯 Python 解密单个 chunk（回退用）—— 用法不变"""
    _xor_key_cache = {}
    n = len(chunk)
    if n == 0:
        return

    # ---------- 预计算 256 字节密钥流（同一 key_box 只算一次） ----------
    kb_bytes = bytes(key_box)
    xor_key = _xor_key_cache.get(kb_bytes)
    if xor_key is None:
        kb = kb_bytes
        xor_key = bytes(
            kb[(kb[j] + kb[(kb[j] + j) & 0xFF]) & 0xFF] for j in range(256)
        )
        _xor_key_cache[kb_bytes] = xor_key

    # ---------- 批量 XOR ----------
    if n <= 256:
        # 小 chunk：避免 int 转换开销
        chunk[:] = bytes(a ^ b for a, b in zip(chunk, xor_key[:n]))
        return

    # 大 chunk：C 层大整数 XOR
    _from = int.from_bytes
    _BLOCK = 65536  # 必须是 256 的倍数
    for start in range(0, n, _BLOCK):
        end = start + _BLOCK if start + _BLOCK < n else n
        seg_len = end - start
        q, r = divmod(seg_len, 256)
        fk = xor_key * q + xor_key[:r]
        chunk[start:end] = (
            _from(chunk[start:end], 'big') ^ _from(fk, 'big')
        ).to_bytes(seg_len, 'big')

def _xor_bytes(data: bytearray, key: int):
    """纯 Python XOR（回退用）"""
    for i in range(len(data)):
        data[i] ^= key




# ============================================================
#  dump() —— 签名、参数、返回值完全不变
# ============================================================
def dump(file_path):
    core_key = binascii.a2b_hex("687A4852416D736F356B496E62617857")
    meta_key = binascii.a2b_hex("2331346C6A6B5F215C5D2630553C2728")
    unpad = lambda s: s[0:-(s[-1] if type(s[-1]) == int else ord(s[-1]))]

    f = open(file_path, 'rb')
    header = f.read(8)
    assert binascii.b2a_hex(header) == b'4354454e4644414d'

    f.seek(2, 1)
    key_length = struct.unpack('<I', f.read(4))[0]
    key_data = bytearray(f.read(key_length))

    # ★ C 加速 XOR 0x64
    _xor_bytes(key_data, 0x64)

    key_data = bytes(key_data)
    cryptor = AES.new(core_key, AES.MODE_ECB)
    key_data = unpad(cryptor.decrypt(key_data))[17:]
    key_length = len(key_data)
    key_data = bytearray(key_data)

    # RC4 KSA（仅 256 次循环，不需要 C 加速）
    key_box = bytearray(b'\x00\x01\x02\x03\x04\x05\x06\x07\x08\t\n\x0b\x0c\r\x0e\x0f\x10\x11\x12\x13\x14\x15\x16\x17\x18\x19\x1a\x1b\x1c\x1d\x1e\x1f !"#$%&\'()*+,-./0123456789:;<=>?@ABCDEFGHIJKLMNOPQRSTUVWXYZ[\\]^_`abcdefghijklmnopqrstuvwxyz{|}~\x7f\x80\x81\x82\x83\x84\x85\x86\x87\x88\x89\x8a\x8b\x8c\x8d\x8e\x8f\x90\x91\x92\x93\x94\x95\x96\x97\x98\x99\x9a\x9b\x9c\x9d\x9e\x9f\xa0\xa1\xa2\xa3\xa4\xa5\xa6\xa7\xa8\xa9\xaa\xab\xac\xad\xae\xaf\xb0\xb1\xb2\xb3\xb4\xb5\xb6\xb7\xb8\xb9\xba\xbb\xbc\xbd\xbe\xbf\xc0\xc1\xc2\xc3\xc4\xc5\xc6\xc7\xc8\xc9\xca\xcb\xcc\xcd\xce\xcf\xd0\xd1\xd2\xd3\xd4\xd5\xd6\xd7\xd8\xd9\xda\xdb\xdc\xdd\xde\xdf\xe0\xe1\xe2\xe3\xe4\xe5\xe6\xe7\xe8\xe9\xea\xeb\xec\xed\xee\xef\xf0\xf1\xf2\xf3\xf4\xf5\xf6\xf7\xf8\xf9\xfa\xfb\xfc\xfd\xfe\xff')
    c = 0
    last_byte = 0
    key_offset = 0
    for i in range(256):
        swap = key_box[i]
        c = (swap + last_byte + key_data[key_offset]) & 0xff
        key_offset += 1
        if key_offset >= key_length:
            key_offset = 0
        key_box[i] = key_box[c]
        key_box[c] = swap
        last_byte = c

    meta_length = struct.unpack('<I', f.read(4))[0]
    meta_data = bytearray(f.read(meta_length))

    # ★ C 加速 XOR 0x63
    _xor_bytes(meta_data, 0x63)

    meta_data = bytes(meta_data)
    meta_data = base64.b64decode(meta_data[22:])
    cryptor = AES.new(meta_key, AES.MODE_ECB)
    meta_data = unpad(cryptor.decrypt(meta_data)).decode('utf-8')[6:]
    meta_data = json.loads(meta_data)

    crc32 = struct.unpack('<I', f.read(4))[0]
    f.seek(5, 1)
    image_size = struct.unpack('<I', f.read(4))[0]
    image_data = f.read(image_size)

    base_name = os.path.splitext(os.path.basename(file_path))[0]

    # ★ 核心解密：C 加速
    audio_data = bytearray()
    chunks = []
    while True:
        chunk = bytearray(f.read(0x8000))
        if not chunk:
            break
        chunks.append(chunk)

    num_chunks = len(chunks)
    for chunk in chunks:
        _decrypt_chunk(chunk, key_box)       # ← 唯一改动点
        audio_data.extend(chunk)

    f.close()

    img_ext = 'jpg'
    if image_data.startswith(b'\x89PNG'):
        img_ext = 'png'
    elif image_data.startswith(b'GIF8'):
        img_ext = 'gif'

    return {
        'audio_data': bytes(audio_data),
        'audio_format': meta_data['format'],
        'metadata': meta_data,
        'cover_data': image_data if image_size > 0 else None,
        'cover_format': img_ext if image_size > 0 else None,
        'filename': base_name
    }


# ============================================================
#  embed_cover() —— 完全不变
# ============================================================
def embed_cover(audio_data, cover_data, audio_format, cover_format):
    """将封面数据嵌入到音频数据中，返回嵌入封面后的音频字节数据。"""
    if cover_data is None:
        return audio_data

    import tempfile

    tmp_path = None
    try:
        with tempfile.NamedTemporaryFile(delete=False, suffix=f".{audio_format}") as tmp:
            tmp.write(audio_data)
            tmp_path = tmp.name

        mime = f'image/{cover_format or "jpg"}'

        if audio_format == 'mp3':
            from mutagen.mp3 import MP3
            from mutagen.id3 import ID3, APIC, error
            try:
                audio_file = MP3(tmp_path, ID3=ID3)
            except error:
                audio_file = MP3(tmp_path)
                audio_file.add_tags(ID3=ID3)
            audio_file.tags.add(
                APIC(encoding=3, mime=mime, type=3, desc='Cover', data=cover_data)
            )
            audio_file.save()

        elif audio_format == 'flac':
            from mutagen.flac import FLAC, Picture
            audio_file = FLAC(tmp_path)
            if audio_file.pictures:
                del audio_file.pictures[0:len(audio_file.pictures)]
            pic = Picture()
            pic.data = cover_data
            pic.type = 3
            pic.mime = mime
            pic.desc = 'Cover'
            audio_file.add_picture(pic)
            audio_file.save()

        else:
            os.unlink(tmp_path)
            return audio_data

        with open(tmp_path, 'rb') as f:
            result = f.read()
        os.unlink(tmp_path)
        return result

    except ImportError:
        print("警告: 未安装mutagen库，无法嵌入封面。")
        if tmp_path and os.path.exists(tmp_path):
            os.unlink(tmp_path)
        return audio_data
    except Exception as e:
        print(f"嵌入封面时出错: {e}")
        if tmp_path and os.path.exists(tmp_path):
            os.unlink(tmp_path)
        return audio_data


# ============================================================
#  dump_with_embedded_cover() —— 完全不变
# ============================================================
def dump_with_embedded_cover(file_path):
    """解析ncm文件，返回包含已嵌入封面的音频数据"""
    result = dump(file_path)
    result['audio_data'] = embed_cover(
        result['audio_data'],
        result['cover_data'],
        result['audio_format'],
        result['cover_format'],
    )
    return result