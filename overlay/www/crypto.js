/* Minimal verified crypto primitives matching Tenda eCos GoAhead backend:
 * 1. encodeBase64Utf8 -> stock common.js Encode()
 * 2. hexMd5           -> stock js/libs/md5.js (RFC 1321)
 * 3. AesTransport     -> stock src/aes_cbc.c (__enc=<urlencode(Base64(IV || AES-128-CBC))>)
 * Created by Ruhul Amin Bokshi
 */
(function (g) {
  "use strict";
  var AES_ENABLED = /*__TENDA_AES_ENABLED__*/true;
  var AES_KEY_STR = "AbDu2ZdTFut6eQ7f";
  var sessKey = null;
  var B64 = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/";

  function utf8Bytes(s) {
    var out = [], i, c;
    for (i = 0; i < s.length; i++) {
      c = s.charCodeAt(i);
      if (c < 128) out.push(c);
      else if (c < 2048) { out.push(192 | (c >> 6)); out.push(128 | (c & 63)); }
      else { out.push(224 | (c >> 12)); out.push(128 | ((c >> 6) & 63)); out.push(128 | (c & 63)); }
    }
    return new Uint8Array(out);
  }

  function b64Bytes(bytes) {
    var out = "", i, n = bytes.length, v, rem, b;
    for (i = 0; i < n; i += 3) {
      v = bytes[i] << 16;
      rem = n - i;
      if (rem > 1) v |= bytes[i + 1] << 8;
      if (rem > 2) v |= bytes[i + 2];
      b = rem > 3 ? 3 : rem;
      out += B64[(v >> 18) & 63] + B64[(v >> 12) & 63];
      out += b >= 2 ? B64[(v >> 6) & 63] : "=";
      out += b >= 3 ? B64[v & 63] : "=";
    }
    return out;
  }

  function encodeBase64Utf8(s) {
    return b64Bytes(utf8Bytes(String(s || "")));
  }

  // RFC 1321 MD5 (ASCII/UTF-8 input)
  function hexMd5(str) {
    var msg = utf8Bytes(String(str || ""));
    var len = msg.length;
    var words = [];
    for (var i = 0; i < len; i++) words[i >> 2] |= msg[i] << ((i % 4) * 8);
    words[len >> 2] |= 0x80 << ((len % 4) * 8);
    var nWords = ((((len + 8) >> 6) + 1) << 4);
    while (words.length < nWords) words.push(0);
    words[nWords - 2] = (len << 3) >>> 0;
    words[nWords - 1] = (len >>> 29) >>> 0;

    function add(x, y) { return (x + y) >>> 0; }
    function rol(v, s) { return ((v << s) | (v >>> (32 - s))) >>> 0; }
    var S = [
      7,12,17,22,7,12,17,22,7,12,17,22,7,12,17,22,
      5,9,14,20,5,9,14,20,5,9,14,20,5,9,14,20,
      4,11,16,23,4,11,16,23,4,11,16,23,4,11,16,23,
      6,10,15,21,6,10,15,21,6,10,15,21,6,10,15,21
    ];
    var K = [
      0xd76aa478,0xe8c7b756,0x242070db,0xc1bdceee,0xf57c0faf,0x4787c62a,0xa8304613,0xfd469501,
      0x698098d8,0x8b44f7af,0xffff5bb1,0x895cd7be,0x6b901122,0xfd987193,0xa679438e,0x49b40821,
      0xf61e2562,0xc040b340,0x265e5a51,0xe9b6c7aa,0xd62f105d,0x02441453,0xd8a1e681,0xe7d3fbc8,
      0x21e1cde6,0xc33707d6,0xf4d50d87,0x455a14ed,0xa9e3e905,0xfcefa3f8,0x676f02d9,0x8d2a4c8a,
      0xfffa3942,0x8771f681,0x6d9d6122,0xfde5380c,0xa4beea44,0x4bdecfa9,0xf6bb4b60,0xbebfbc70,
      0x289b7ec6,0xeaa127fa,0xd4ef3085,0x04881d05,0xd9d4d039,0xe6db99e5,0x1fa27cf8,0xc4ac5665,
      0xf4292244,0x432aff97,0xab9423a7,0xfc93a039,0x655b59c3,0x8f0ccc92,0xffeff47d,0x85845dd1,
      0x6fa87e4f,0xfe2ce6e0,0xa3014314,0x4e0811a1,0xf7537e82,0xbd3af235,0x2ad7d2bb,0xeb86d391
    ];
    var a0 = 0x67452301, b0 = 0xefcdab89, c0 = 0x98badcfe, d0 = 0x10325476;
    for (var o = 0; o < nWords; o += 16) {
      var A = a0, B = b0, C = c0, D = d0;
      for (var j = 0; j < 64; j++) {
        var F, idx;
        if (j < 16) { F = (B & C) | ((~B) & D); idx = j; }
        else if (j < 32) { F = (D & B) | ((~D) & C); idx = (5 * j + 1) & 15; }
        else if (j < 48) { F = B ^ C ^ D; idx = (3 * j + 5) & 15; }
        else { F = C ^ (B | (~D)); idx = (7 * j) & 15; }
        var tmp = D;
        D = C;
        C = B;
        B = add(B, rol(add(add(A, F >>> 0), add(K[j], words[o + idx] >>> 0)), S[j]));
        A = tmp;
      }
      a0 = add(a0, A); b0 = add(b0, B); c0 = add(c0, C); d0 = add(d0, D);
    }
    var hex = "", arr = [a0, b0, c0, d0];
    for (var t = 0; t < 4; t++) {
      for (var b = 0; b < 4; b++) {
        var v = (arr[t] >>> (b * 8)) & 255;
        hex += (v < 16 ? "0" : "") + v.toString(16);
      }
    }
    return hex;
  }

  // FIPS-197 AES-128-CBC (matches Tenda src/aes_cbc.c)
  var SBOX = [
    99,124,119,123,242,107,111,197,48,1,103,43,254,215,171,118,202,130,201,125,250,89,71,240,173,212,162,175,156,164,114,192,
    183,253,147,38,54,63,247,204,52,165,229,241,113,216,49,21,4,199,35,195,24,150,5,154,7,18,128,226,235,39,178,117,
    9,131,44,26,27,110,90,160,82,59,214,179,41,227,47,132,83,209,0,237,32,252,177,91,106,203,190,57,74,76,88,207,
    208,239,170,251,67,77,51,133,69,249,2,127,80,60,159,168,81,163,64,143,146,157,56,245,188,182,218,33,16,255,243,210,
    205,12,19,236,95,151,68,23,196,167,126,61,100,93,25,115,96,129,79,220,34,42,144,136,70,238,184,20,222,94,11,219,
    224,50,58,10,73,6,36,92,194,211,172,98,145,149,228,121,231,200,55,109,141,213,78,169,108,86,244,234,101,122,174,8,
    186,120,37,46,28,166,180,198,232,221,116,31,75,189,139,138,112,62,181,102,72,3,246,14,97,53,87,185,134,193,29,158,
    225,248,152,17,105,217,142,148,155,30,135,233,206,85,40,223,140,161,137,13,191,230,66,104,65,153,45,15,176,84,187,22
  ];
  var RCON = [0,1,2,4,8,16,32,64,128,27,54];
  function xtime(x) { return ((x << 1) & 255) ^ ((x & 128) ? 27 : 0); }
  function expandKey(key) {
    var w = new Uint8Array(176), i;
    for (i = 0; i < 16; i++) w[i] = key[i];
    for (i = 4; i < 44; i++) {
      var t0 = w[(i-1)*4], t1 = w[(i-1)*4+1], t2 = w[(i-1)*4+2], t3 = w[(i-1)*4+3];
      if (i % 4 === 0) { var tmp = t0; t0 = SBOX[t1] ^ RCON[i >> 2]; t1 = SBOX[t2]; t2 = SBOX[t3]; t3 = SBOX[tmp]; }
      w[i*4] = w[(i-4)*4] ^ t0; w[i*4+1] = w[(i-4)*4+1] ^ t1;
      w[i*4+2] = w[(i-4)*4+2] ^ t2; w[i*4+3] = w[(i-4)*4+3] ^ t3;
    }
    return w;
  }
  function encBlk(rk, s) {
    var i, c, t;
    for (i = 0; i < 16; i++) s[i] ^= rk[i];
    for (var r = 1; r <= 10; r++) {
      for (i = 0; i < 16; i++) s[i] = SBOX[s[i]];
      t = s[1]; s[1] = s[5]; s[5] = s[9]; s[9] = s[13]; s[13] = t;
      t = s[2]; s[2] = s[10]; s[10] = t; t = s[6]; s[6] = s[14]; s[14] = t;
      t = s[3]; s[3] = s[15]; s[15] = s[11]; s[11] = s[7]; s[7] = t;
      if (r < 10) {
        for (c = 0; c < 4; c++) {
          var o = c*4, a0 = s[o], a1 = s[o+1], a2 = s[o+2], a3 = s[o+3];
          s[o]   = xtime(a0) ^ xtime(a1) ^ a1 ^ a2 ^ a3;
          s[o+1] = a0 ^ xtime(a1) ^ xtime(a2) ^ a2 ^ a3;
          s[o+2] = a0 ^ a1 ^ xtime(a2) ^ xtime(a3) ^ a3;
          s[o+3] = xtime(a0) ^ a0 ^ a1 ^ a2 ^ xtime(a3);
        }
      }
      for (i = 0; i < 16; i++) s[i] ^= rk[r*16 + i];
    }
  }
  function activeKey() {
    if (sessKey) return sessKey;
    var k = new Uint8Array(16);
    for (var i = 0; i < 16; i++) k[i] = AES_KEY_STR.charCodeAt(i) & 255;
    return k;
  }
  function setRandom(hex32) {
    hex32 = String(hex32 || "").trim();
    if (!/^[0-9a-fA-F]{32}$/.test(hex32)) { sessKey = null; return false; }
    var k = new Uint8Array(16);
    for (var i = 0; i < 16; i++) k[i] = (AES_KEY_STR.charCodeAt(i) & 255) ^ parseInt(hex32.substr(i*2, 2), 16);
    sessKey = k;
    return true;
  }
  function encryptWire(plain, explicitIv) {
    var rk = expandKey(activeKey());
    var iv = explicitIv || new Uint8Array(16);
    if (!explicitIv) {
      if (g.crypto && g.crypto.getRandomValues) g.crypto.getRandomValues(iv);
      else for (var r = 0; r < 16; r++) iv[r] = (Math.random() * 256) | 0;
    }
    var src = utf8Bytes(plain);
    var pad = 16 - (src.length % 16);
    var data = new Uint8Array(src.length + pad);
    data.set(src);
    for (var p = 0; p < pad; p++) data[src.length + p] = pad;
    var out = new Uint8Array(16 + data.length);
    out.set(iv, 0);
    var prev = iv;
    for (var off = 0; off < data.length; off += 16) {
      var blk = new Uint8Array(16);
      for (var j = 0; j < 16; j++) blk[j] = data[off + j] ^ prev[j];
      encBlk(rk, blk);
      out.set(blk, 16 + off);
      prev = blk;
    }
    return b64Bytes(out);
  }
  function encodePostBody(formStr) {
    return AES_ENABLED ? ("__enc=" + encodeURIComponent(encryptWire(formStr))) : formStr;
  }

  g.MinCrypto = {
    aesEnabled: AES_ENABLED,
    encodeBase64Utf8: encodeBase64Utf8,
    hexMd5: hexMd5,
    setRandom: setRandom,
    encryptWire: encryptWire,
    encodePostBody: encodePostBody
  };
})(typeof window !== "undefined" ? window : globalThis);
