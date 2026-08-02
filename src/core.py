import binascii
import struct
import base64
import json
import os
import sys
import platform
import ctypes
from Crypto.Cipher import AES


# ============================================================
#  C 加速库加载（加载失败自动回退纯 Python）
# ============================================================
_ncm_lib = None

def _load_ncm_lib():
    """尝试加载 C 加速库，失败返回 None"""
    global _ncm_lib
    if _ncm_lib is not None:
        return _ncm_lib

    lib_name = "ncm_core"

    # Android 环境
    if "ANDROID_ARGUMENT" in os.environ:
        machine = platform.machine()
        arch = "arm64-v8a" if machine == "aarch64" else "armeabi-v7a"
        search_dirs = [
            os.path.join(os.path.dirname(__file__), "libs", arch),
            os.path.join(os.path.dirname(__file__), "assets", "libs", arch),
            os.environ.get("P4A_NATIVE_LIB_DIR", ""),
        ]
        so_name = f"lib{lib_name}.so"
    # 桌面环境
    else:
        search_dirs = [
            os.path.dirname(__file__) or ".",
            os.path.join(os.path.dirname(__file__) or ".", "assets", "libs"),
        ]
        if sys.platform == "win32":
            so_name = f"{lib_name}.dll"
        elif sys.platform == "darwin":
            so_name = f"lib{lib_name}.dylib"
        else:
            so_name = f"lib{lib_name}.so"

    for d in search_dirs:
        if not d:
            continue
        path = os.path.join(d, so_name)
        if os.path.exists(path):
            try:
                lib = ctypes.CDLL(path)
                # 声明函数签名
                lib.ncm_decrypt_chunk.argtypes = [
                    ctypes.POINTER(ctypes.c_uint8),
                    ctypes.c_int,
                    ctypes.POINTER(ctypes.c_uint8),
                ]
                lib.ncm_decrypt_chunk.restype = None

                lib.xor_bytes.argtypes = [
                    ctypes.POINTER(ctypes.c_uint8),
                    ctypes.c_int,
                    ctypes.c_uint8,
                ]
                lib.xor_bytes.restype = None

                _ncm_lib = lib
                print(f"[ncm_fast] C 加速库已加载: {path}")
                return lib
            except OSError as e:
                print(f"[ncm_fast] 加载失败: {e}")

    print("[ncm_fast] 未找到 C 库，使用纯 Python 回退（速度较慢）")
    return None


# 模块加载时尝试一次
_load_ncm_lib()


# ============================================================
#  纯 Python 回退实现
# ============================================================
def _py_decrypt_chunk(chunk: bytearray, key_box: bytearray):
    """纯 Python 解密单个 chunk（回退用）"""
    chunk_length = len(chunk)
    for i in range(1, chunk_length + 1):
        j = i & 0xff
        chunk[i - 1] ^= key_box[(key_box[j] + key_box[(key_box[j] + j) & 0xff]) & 0xff]


def _py_xor_bytes(data: bytearray, key: int):
    """纯 Python XOR（回退用）"""
    for i in range(len(data)):
        data[i] ^= key


# ============================================================
#  统一调用接口（自动选择 C 或 Python）
# ============================================================
def _decrypt_chunk(chunk: bytearray, key_box: bytearray):
    lib = _ncm_lib
    if lib is not None:
        n = len(chunk)
        c_chunk = (ctypes.c_uint8 * n).from_buffer(chunk)
        c_kbox  = (ctypes.c_uint8 * 256).from_buffer(key_box)
        lib.ncm_decrypt_chunk(c_chunk, n, c_kbox)
    else:
        _py_decrypt_chunk(chunk, key_box)


def _xor_bytes(data: bytearray, key: int):
    lib = _ncm_lib
    if lib is not None:
        n = len(data)
        c_data = (ctypes.c_uint8 * n).from_buffer(data)
        lib.xor_bytes(c_data, n, ctypes.c_uint8(key))
    else:
        _py_xor_bytes(data, key)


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
    key_box = bytearray(range(256))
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