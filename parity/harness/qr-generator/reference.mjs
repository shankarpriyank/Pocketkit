// Reference functions for the `qr-generator` implementation (tools qr-generator, wifi-qr, vcard-qr).
// PRIVATE: copied from the unlicensed Jellykit mirror; never publish. Offline only.
//
// Source: ~/Projects/jellykit-local/readable/chunks/0efbqj_birxh9.js
//   module 522394  the QR encoder, makeQr, qrPayload, describePayload, drawQr, qrSvg
//   module 153626  safeColor (shared with the barcode generator)
//   module 354167  presetString
//   module 781296  the tool component (defaults, empty check, status line, low-contrast check)
//
// The encoder is Kazuhiko Arase's "qrcode-generator" (MIT), the ES2015 build (`let` everywhere,
// createTableTag/createSvgTag/createDataURL/createImgTag/createASCII/renderTo2dContext, a GIF
// encoder for data URLs). Fingerprints: the RS block table starting [1,26,19],[1,26,16]..., the
// pattern-position table [6,18],[6,22]..., BCH generators 1335 / 7973 and mask 21522, the
// non-standard penalty function (3x3 neighbour count, 1011101 runs, 10*|dark%-50|/5).
//
// Names are the library's original names; logic is byte-for-byte except two TEST HOOKS, marked,
// that do not change what the site computes:
//   - make(forcedMask): when given, uses that mask instead of the best one;
//   - getMaskPattern(): the mask that make() used.
// Left out as UI-only: createTableTag, createSvgTag, createDataURL, createImgTag, createASCII,
// renderTo2dContext, the GIF/base64 helpers and createStringToBytes (only used for SJIS).

export const qrcode = function (typeNumber, errorCorrectionLevel) {
  let _typeNumber = typeNumber,
    _errorCorrectionLevel = QRErrorCorrectionLevel[errorCorrectionLevel],
    _modules = null,
    _moduleCount = 0,
    _dataCache = null,
    _dataList = [],
    _this = {},
    _maskPattern = null, // TEST HOOK
    makeImpl = function (test, maskPattern) {
      ((_modules = (function (moduleCount) {
        let modules = Array(moduleCount);
        for (let row = 0; row < moduleCount; row += 1) {
          modules[row] = Array(moduleCount);
          for (let col = 0; col < moduleCount; col += 1) modules[row][col] = null;
        }
        return modules;
      })((_moduleCount = 4 * _typeNumber + 17))),
        setupPositionProbePattern(0, 0),
        setupPositionProbePattern(_moduleCount - 7, 0),
        setupPositionProbePattern(0, _moduleCount - 7),
        setupPositionAdjustPattern(),
        setupTimingPattern(),
        setupTypeInfo(test, maskPattern),
        _typeNumber >= 7 && setupTypeNumber(test),
        null == _dataCache && (_dataCache = createData(_typeNumber, _errorCorrectionLevel, _dataList)),
        mapData(_dataCache, maskPattern));
    },
    setupPositionProbePattern = function (row, col) {
      for (let r = -1; r <= 7; r += 1)
        if (!(row + r <= -1) && !(_moduleCount <= row + r))
          for (let c = -1; c <= 7; c += 1)
            col + c <= -1 ||
              _moduleCount <= col + c ||
              ((0 <= r && r <= 6 && (0 == c || 6 == c)) ||
              (0 <= c && c <= 6 && (0 == r || 6 == r)) ||
              (2 <= r && r <= 4 && 2 <= c && c <= 4)
                ? (_modules[row + r][col + c] = !0)
                : (_modules[row + r][col + c] = !1));
    },
    getBestMaskPattern = function () {
      let minLostPoint = 0,
        pattern = 0;
      for (let i = 0; i < 8; i += 1) {
        makeImpl(!0, i);
        let lostPoint = QRUtil.getLostPoint(_this);
        (0 == i || minLostPoint > lostPoint) && ((minLostPoint = lostPoint), (pattern = i));
      }
      return pattern;
    },
    setupTimingPattern = function () {
      for (let r = 8; r < _moduleCount - 8; r += 1) null == _modules[r][6] && (_modules[r][6] = r % 2 == 0);
      for (let c = 8; c < _moduleCount - 8; c += 1) null == _modules[6][c] && (_modules[6][c] = c % 2 == 0);
    },
    setupPositionAdjustPattern = function () {
      let pos = QRUtil.getPatternPosition(_typeNumber);
      for (let i = 0; i < pos.length; i += 1)
        for (let j = 0; j < pos.length; j += 1) {
          let row = pos[i],
            col = pos[j];
          if (null == _modules[row][col])
            for (let r = -2; r <= 2; r += 1)
              for (let c = -2; c <= 2; c += 1)
                -2 == r || 2 == r || -2 == c || 2 == c || (0 == r && 0 == c)
                  ? (_modules[row + r][col + c] = !0)
                  : (_modules[row + r][col + c] = !1);
        }
    },
    setupTypeNumber = function (test) {
      let bits = QRUtil.getBCHTypeNumber(_typeNumber);
      for (let i = 0; i < 18; i += 1) {
        let mod = !test && ((bits >> i) & 1) == 1;
        _modules[Math.floor(i / 3)][(i % 3) + _moduleCount - 8 - 3] = mod;
      }
      for (let i = 0; i < 18; i += 1) {
        let mod = !test && ((bits >> i) & 1) == 1;
        _modules[(i % 3) + _moduleCount - 8 - 3][Math.floor(i / 3)] = mod;
      }
    },
    setupTypeInfo = function (test, maskPattern) {
      let data = (_errorCorrectionLevel << 3) | maskPattern,
        bits = QRUtil.getBCHTypeInfo(data);
      for (let i = 0; i < 15; i += 1) {
        let mod = !test && ((bits >> i) & 1) == 1;
        i < 6 ? (_modules[i][8] = mod) : i < 8 ? (_modules[i + 1][8] = mod) : (_modules[_moduleCount - 15 + i][8] = mod);
      }
      for (let i = 0; i < 15; i += 1) {
        let mod = !test && ((bits >> i) & 1) == 1;
        i < 8
          ? (_modules[8][_moduleCount - i - 1] = mod)
          : i < 9
            ? (_modules[8][15 - i - 1 + 1] = mod)
            : (_modules[8][15 - i - 1] = mod);
      }
      _modules[_moduleCount - 8][8] = !test;
    },
    mapData = function (data, maskPattern) {
      let inc = -1,
        row = _moduleCount - 1,
        bitIndex = 7,
        byteIndex = 0,
        maskFunc = QRUtil.getMaskFunction(maskPattern);
      for (let col = _moduleCount - 1; col > 0; col -= 2)
        for (6 == col && (col -= 1); ;) {
          for (let c = 0; c < 2; c += 1)
            if (null == _modules[row][col - c]) {
              let dark = !1;
              (byteIndex < data.length && (dark = ((data[byteIndex] >>> bitIndex) & 1) == 1),
                maskFunc(row, col - c) && (dark = !dark),
                (_modules[row][col - c] = dark),
                -1 == (bitIndex -= 1) && ((byteIndex += 1), (bitIndex = 7)));
            }
          if ((row += inc) < 0 || _moduleCount <= row) {
            ((row -= inc), (inc = -inc));
            break;
          }
        }
    },
    createBytes = function (buffer, rsBlocks) {
      let offset = 0,
        maxDcCount = 0,
        maxEcCount = 0,
        dcdata = Array(rsBlocks.length),
        ecdata = Array(rsBlocks.length);
      for (let r = 0; r < rsBlocks.length; r += 1) {
        let dcCount = rsBlocks[r].dataCount,
          ecCount = rsBlocks[r].totalCount - dcCount;
        ((maxDcCount = Math.max(maxDcCount, dcCount)),
          (maxEcCount = Math.max(maxEcCount, ecCount)),
          (dcdata[r] = Array(dcCount)));
        for (let i = 0; i < dcdata[r].length; i += 1) dcdata[r][i] = 255 & buffer.getBuffer()[i + offset];
        offset += dcCount;
        let rsPoly = QRUtil.getErrorCorrectPolynomial(ecCount),
          modPoly = qrPolynomial(dcdata[r], rsPoly.getLength() - 1).mod(rsPoly);
        ecdata[r] = Array(rsPoly.getLength() - 1);
        for (let i = 0; i < ecdata[r].length; i += 1) {
          let modIndex = i + modPoly.getLength() - ecdata[r].length;
          ecdata[r][i] = modIndex >= 0 ? modPoly.getAt(modIndex) : 0;
        }
      }
      let totalCodeCount = 0;
      for (let i = 0; i < rsBlocks.length; i += 1) totalCodeCount += rsBlocks[i].totalCount;
      let data = Array(totalCodeCount),
        index = 0;
      for (let i = 0; i < maxDcCount; i += 1)
        for (let r = 0; r < rsBlocks.length; r += 1) i < dcdata[r].length && ((data[index] = dcdata[r][i]), (index += 1));
      for (let i = 0; i < maxEcCount; i += 1)
        for (let r = 0; r < rsBlocks.length; r += 1) i < ecdata[r].length && ((data[index] = ecdata[r][i]), (index += 1));
      return data;
    },
    createData = function (typeNumber, errorCorrectionLevel, dataList) {
      let rsBlocks = QRRSBlock.getRSBlocks(typeNumber, errorCorrectionLevel),
        buffer = qrBitBuffer();
      for (let i = 0; i < dataList.length; i += 1) {
        let data = dataList[i];
        (buffer.put(data.getMode(), 4),
          buffer.put(data.getLength(), QRUtil.getLengthInBits(data.getMode(), typeNumber)),
          data.write(buffer));
      }
      let totalDataCount = 0;
      for (let i = 0; i < rsBlocks.length; i += 1) totalDataCount += rsBlocks[i].dataCount;
      if (buffer.getLengthInBits() > 8 * totalDataCount)
        throw "code length overflow. (" + buffer.getLengthInBits() + ">" + 8 * totalDataCount + ")";
      for (buffer.getLengthInBits() + 4 <= 8 * totalDataCount && buffer.put(0, 4); buffer.getLengthInBits() % 8 != 0;)
        buffer.putBit(!1);
      for (; !(buffer.getLengthInBits() >= 8 * totalDataCount) && (buffer.put(236, 8), !(buffer.getLengthInBits() >= 8 * totalDataCount));) {
        buffer.put(17, 8);
      }
      return createBytes(buffer, rsBlocks);
    };
  ((_this.addData = function (data, mode) {
    let newData = null;
    switch ((mode = mode || "Byte")) {
      case "Numeric":
        newData = qrNumber(data);
        break;
      case "Alphanumeric":
        newData = qrAlphaNum(data);
        break;
      case "Byte":
        newData = qr8BitByte(data);
        break;
      case "Kanji":
        newData = qrKanji(data);
        break;
      default:
        throw "mode:" + mode;
    }
    (_dataList.push(newData), (_dataCache = null));
  }),
    (_this.isDark = function (row, col) {
      if (row < 0 || _moduleCount <= row || col < 0 || _moduleCount <= col) throw row + "," + col;
      return _modules[row][col];
    }),
    (_this.getModuleCount = function () {
      return _moduleCount;
    }),
    (_this.make = function (forcedMask /* TEST HOOK */) {
      if (_typeNumber < 1) {
        let typeNumber = 1;
        for (; typeNumber < 40; typeNumber++) {
          let rsBlocks = QRRSBlock.getRSBlocks(typeNumber, _errorCorrectionLevel),
            buffer = qrBitBuffer();
          for (let i = 0; i < _dataList.length; i++) {
            let data = _dataList[i];
            (buffer.put(data.getMode(), 4),
              buffer.put(data.getLength(), QRUtil.getLengthInBits(data.getMode(), typeNumber)),
              data.write(buffer));
          }
          let totalDataCount = 0;
          for (let i = 0; i < rsBlocks.length; i++) totalDataCount += rsBlocks[i].dataCount;
          if (buffer.getLengthInBits() <= 8 * totalDataCount) break;
        }
        _typeNumber = typeNumber;
      }
      // Site: makeImpl(!1, getBestMaskPattern());
      _maskPattern = forcedMask === undefined ? getBestMaskPattern() : forcedMask; // TEST HOOK
      makeImpl(!1, _maskPattern);
    }),
    (_this.getMaskPattern = function () {
      return _maskPattern; // TEST HOOK
    }),
    (_this.getTypeNumber = function () {
      return _typeNumber; // TEST HOOK (read-only)
    }));
  return _this;
};

qrcode.stringToBytes = function (s) {
  let bytes = [];
  for (let i = 0; i < s.length; i += 1) {
    let c = s.charCodeAt(i);
    bytes.push(255 & c);
  }
  return bytes;
};

const QRErrorCorrectionLevel = { L: 1, M: 0, Q: 3, H: 2 };

const PATTERN_POSITION_TABLE = [
  [],
  [6, 18],
  [6, 22],
  [6, 26],
  [6, 30],
  [6, 34],
  [6, 22, 38],
  [6, 24, 42],
  [6, 26, 46],
  [6, 28, 50],
  [6, 30, 54],
  [6, 32, 58],
  [6, 34, 62],
  [6, 26, 46, 66],
  [6, 26, 48, 70],
  [6, 26, 50, 74],
  [6, 30, 54, 78],
  [6, 30, 56, 82],
  [6, 30, 58, 86],
  [6, 34, 62, 90],
  [6, 28, 50, 72, 94],
  [6, 26, 50, 74, 98],
  [6, 30, 54, 78, 102],
  [6, 28, 54, 80, 106],
  [6, 32, 58, 84, 110],
  [6, 30, 58, 86, 114],
  [6, 34, 62, 90, 118],
  [6, 26, 50, 74, 98, 122],
  [6, 30, 54, 78, 102, 126],
  [6, 26, 52, 78, 104, 130],
  [6, 30, 56, 82, 108, 134],
  [6, 34, 60, 86, 112, 138],
  [6, 30, 58, 86, 114, 142],
  [6, 34, 62, 90, 118, 146],
  [6, 30, 54, 78, 102, 126, 150],
  [6, 24, 50, 76, 102, 128, 154],
  [6, 28, 54, 80, 106, 132, 158],
  [6, 32, 58, 84, 110, 136, 162],
  [6, 26, 54, 82, 110, 138, 166],
  [6, 30, 58, 86, 114, 142, 170],
];

const QRUtil = (function () {
  let _this = {},
    getBCHDigit = function (data) {
      let digit = 0;
      for (; 0 != data;) ((digit += 1), (data >>>= 1));
      return digit;
    };
  _this.getBCHTypeInfo = function (data) {
    let d = data << 10;
    for (; getBCHDigit(d) - getBCHDigit(1335) >= 0;) d ^= 1335 << (getBCHDigit(d) - getBCHDigit(1335));
    return ((data << 10) | d) ^ 21522;
  };
  _this.getBCHTypeNumber = function (data) {
    let d = data << 12;
    for (; getBCHDigit(d) - getBCHDigit(7973) >= 0;) d ^= 7973 << (getBCHDigit(d) - getBCHDigit(7973));
    return (data << 12) | d;
  };
  _this.getPatternPosition = function (typeNumber) {
    return PATTERN_POSITION_TABLE[typeNumber - 1];
  };
  _this.getMaskFunction = function (maskPattern) {
    switch (maskPattern) {
      case 0:
        return function (i, j) {
          return (i + j) % 2 == 0;
        };
      case 1:
        return function (i, j) {
          return i % 2 == 0;
        };
      case 2:
        return function (i, j) {
          return j % 3 == 0;
        };
      case 3:
        return function (i, j) {
          return (i + j) % 3 == 0;
        };
      case 4:
        return function (i, j) {
          return (Math.floor(i / 2) + Math.floor(j / 3)) % 2 == 0;
        };
      case 5:
        return function (i, j) {
          return ((i * j) % 2) + ((i * j) % 3) == 0;
        };
      case 6:
        return function (i, j) {
          return (((i * j) % 2) + ((i * j) % 3)) % 2 == 0;
        };
      case 7:
        return function (i, j) {
          return (((i * j) % 3) + ((i + j) % 2)) % 2 == 0;
        };
      default:
        throw "bad maskPattern:" + maskPattern;
    }
  };
  _this.getErrorCorrectPolynomial = function (errorCorrectLength) {
    let a = qrPolynomial([1], 0);
    for (let i = 0; i < errorCorrectLength; i += 1) a = a.multiply(qrPolynomial([1, QRMath.gexp(i)], 0));
    return a;
  };
  _this.getLengthInBits = function (mode, type) {
    if (1 <= type && type < 10)
      switch (mode) {
        case 1:
          return 10;
        case 2:
          return 9;
        case 4:
        case 8:
          return 8;
        default:
          throw "mode:" + mode;
      }
    if (type < 27)
      switch (mode) {
        case 1:
          return 12;
        case 2:
          return 11;
        case 4:
          return 16;
        case 8:
          return 10;
        default:
          throw "mode:" + mode;
      }
    if (type < 41)
      switch (mode) {
        case 1:
          return 14;
        case 2:
          return 13;
        case 4:
          return 16;
        case 8:
          return 12;
        default:
          throw "mode:" + mode;
      }
    throw "type:" + type;
  };
  _this.getLostPoint = function (qrcode) {
    let moduleCount = qrcode.getModuleCount(),
      lostPoint = 0;
    for (let row = 0; row < moduleCount; row += 1)
      for (let col = 0; col < moduleCount; col += 1) {
        let sameCount = 0,
          dark = qrcode.isDark(row, col);
        for (let r = -1; r <= 1; r += 1)
          if (!(row + r < 0) && !(moduleCount <= row + r))
            for (let c = -1; c <= 1; c += 1)
              col + c < 0 ||
                moduleCount <= col + c ||
                ((0 != r || 0 != c) && dark == qrcode.isDark(row + r, col + c) && (sameCount += 1));
        sameCount > 5 && (lostPoint += 3 + sameCount - 5);
      }
    for (let row = 0; row < moduleCount - 1; row += 1)
      for (let col = 0; col < moduleCount - 1; col += 1) {
        let count = 0;
        (qrcode.isDark(row, col) && (count += 1),
          qrcode.isDark(row + 1, col) && (count += 1),
          qrcode.isDark(row, col + 1) && (count += 1),
          qrcode.isDark(row + 1, col + 1) && (count += 1),
          (0 == count || 4 == count) && (lostPoint += 3));
      }
    for (let row = 0; row < moduleCount; row += 1)
      for (let col = 0; col < moduleCount - 6; col += 1)
        qrcode.isDark(row, col) &&
          !qrcode.isDark(row, col + 1) &&
          qrcode.isDark(row, col + 2) &&
          qrcode.isDark(row, col + 3) &&
          qrcode.isDark(row, col + 4) &&
          !qrcode.isDark(row, col + 5) &&
          qrcode.isDark(row, col + 6) &&
          (lostPoint += 40);
    for (let col = 0; col < moduleCount; col += 1)
      for (let row = 0; row < moduleCount - 6; row += 1)
        qrcode.isDark(row, col) &&
          !qrcode.isDark(row + 1, col) &&
          qrcode.isDark(row + 2, col) &&
          qrcode.isDark(row + 3, col) &&
          qrcode.isDark(row + 4, col) &&
          !qrcode.isDark(row + 5, col) &&
          qrcode.isDark(row + 6, col) &&
          (lostPoint += 40);
    let darkCount = 0;
    for (let col = 0; col < moduleCount; col += 1)
      for (let row = 0; row < moduleCount; row += 1) qrcode.isDark(row, col) && (darkCount += 1);
    return lostPoint + 10 * (Math.abs((100 * darkCount) / moduleCount / moduleCount - 50) / 5);
  };
  return _this;
})();

const QRMath = (function () {
  let EXP_TABLE = Array(256),
    LOG_TABLE = Array(256);
  for (let i = 0; i < 8; i += 1) EXP_TABLE[i] = 1 << i;
  for (let i = 8; i < 256; i += 1) EXP_TABLE[i] = EXP_TABLE[i - 4] ^ EXP_TABLE[i - 5] ^ EXP_TABLE[i - 6] ^ EXP_TABLE[i - 8];
  for (let i = 0; i < 255; i += 1) LOG_TABLE[EXP_TABLE[i]] = i;
  let _this = {};
  _this.glog = function (n) {
    if (n < 1) throw "glog(" + n + ")";
    return LOG_TABLE[n];
  };
  _this.gexp = function (n) {
    for (; n < 0;) n += 255;
    for (; n >= 256;) n -= 255;
    return EXP_TABLE[n];
  };
  return _this;
})();

const qrPolynomial = function (num, shift) {
  if (void 0 === num.length) throw num.length + "/" + shift;
  let _num = (function () {
      let offset = 0;
      for (; offset < num.length && 0 == num[offset];) offset += 1;
      let _num = Array(num.length - offset + shift);
      for (let i = 0; i < num.length - offset; i += 1) _num[i] = num[i + offset];
      return _num;
    })(),
    _this = {};
  _this.getAt = function (index) {
    return _num[index];
  };
  _this.getLength = function () {
    return _num.length;
  };
  _this.multiply = function (e) {
    let num = Array(_this.getLength() + e.getLength() - 1);
    for (let i = 0; i < _this.getLength(); i += 1)
      for (let j = 0; j < e.getLength(); j += 1) num[i + j] ^= QRMath.gexp(QRMath.glog(_this.getAt(i)) + QRMath.glog(e.getAt(j)));
    return qrPolynomial(num, 0);
  };
  _this.mod = function (e) {
    if (_this.getLength() - e.getLength() < 0) return _this;
    let ratio = QRMath.glog(_this.getAt(0)) - QRMath.glog(e.getAt(0)),
      num = Array(_this.getLength());
    for (let i = 0; i < _this.getLength(); i += 1) num[i] = _this.getAt(i);
    for (let i = 0; i < e.getLength(); i += 1) num[i] ^= QRMath.gexp(QRMath.glog(e.getAt(i)) + ratio);
    return qrPolynomial(num, 0).mod(e);
  };
  return _this;
};

const RS_BLOCK_TABLE = [
  [1, 26, 19], [1, 26, 16], [1, 26, 13], [1, 26, 9],
  [1, 44, 34], [1, 44, 28], [1, 44, 22], [1, 44, 16],
  [1, 70, 55], [1, 70, 44], [2, 35, 17], [2, 35, 13],
  [1, 100, 80], [2, 50, 32], [2, 50, 24], [4, 25, 9],
  [1, 134, 108], [2, 67, 43], [2, 33, 15, 2, 34, 16], [2, 33, 11, 2, 34, 12],
  [2, 86, 68], [4, 43, 27], [4, 43, 19], [4, 43, 15],
  [2, 98, 78], [4, 49, 31], [2, 32, 14, 4, 33, 15], [4, 39, 13, 1, 40, 14],
  [2, 121, 97], [2, 60, 38, 2, 61, 39], [4, 40, 18, 2, 41, 19], [4, 40, 14, 2, 41, 15],
  [2, 146, 116], [3, 58, 36, 2, 59, 37], [4, 36, 16, 4, 37, 17], [4, 36, 12, 4, 37, 13],
  [2, 86, 68, 2, 87, 69], [4, 69, 43, 1, 70, 44], [6, 43, 19, 2, 44, 20], [6, 43, 15, 2, 44, 16],
  [4, 101, 81], [1, 80, 50, 4, 81, 51], [4, 50, 22, 4, 51, 23], [3, 36, 12, 8, 37, 13],
  [2, 116, 92, 2, 117, 93], [6, 58, 36, 2, 59, 37], [4, 46, 20, 6, 47, 21], [7, 42, 14, 4, 43, 15],
  [4, 133, 107], [8, 59, 37, 1, 60, 38], [8, 44, 20, 4, 45, 21], [12, 33, 11, 4, 34, 12],
  [3, 145, 115, 1, 146, 116], [4, 64, 40, 5, 65, 41], [11, 36, 16, 5, 37, 17], [11, 36, 12, 5, 37, 13],
  [5, 109, 87, 1, 110, 88], [5, 65, 41, 5, 66, 42], [5, 54, 24, 7, 55, 25], [11, 36, 12, 7, 37, 13],
  [5, 122, 98, 1, 123, 99], [7, 73, 45, 3, 74, 46], [15, 43, 19, 2, 44, 20], [3, 45, 15, 13, 46, 16],
  [1, 135, 107, 5, 136, 108], [10, 74, 46, 1, 75, 47], [1, 50, 22, 15, 51, 23], [2, 42, 14, 17, 43, 15],
  [5, 150, 120, 1, 151, 121], [9, 69, 43, 4, 70, 44], [17, 50, 22, 1, 51, 23], [2, 42, 14, 19, 43, 15],
  [3, 141, 113, 4, 142, 114], [3, 70, 44, 11, 71, 45], [17, 47, 21, 4, 48, 22], [9, 39, 13, 16, 40, 14],
  [3, 135, 107, 5, 136, 108], [3, 67, 41, 13, 68, 42], [15, 54, 24, 5, 55, 25], [15, 43, 15, 10, 44, 16],
  [4, 144, 116, 4, 145, 117], [17, 68, 42], [17, 50, 22, 6, 51, 23], [19, 46, 16, 6, 47, 17],
  [2, 139, 111, 7, 140, 112], [17, 74, 46], [7, 54, 24, 16, 55, 25], [34, 37, 13],
  [4, 151, 121, 5, 152, 122], [4, 75, 47, 14, 76, 48], [11, 54, 24, 14, 55, 25], [16, 45, 15, 14, 46, 16],
  [6, 147, 117, 4, 148, 118], [6, 73, 45, 14, 74, 46], [11, 54, 24, 16, 55, 25], [30, 46, 16, 2, 47, 17],
  [8, 132, 106, 4, 133, 107], [8, 75, 47, 13, 76, 48], [7, 54, 24, 22, 55, 25], [22, 45, 15, 13, 46, 16],
  [10, 142, 114, 2, 143, 115], [19, 74, 46, 4, 75, 47], [28, 50, 22, 6, 51, 23], [33, 46, 16, 4, 47, 17],
  [8, 152, 122, 4, 153, 123], [22, 73, 45, 3, 74, 46], [8, 53, 23, 26, 54, 24], [12, 45, 15, 28, 46, 16],
  [3, 147, 117, 10, 148, 118], [3, 73, 45, 23, 74, 46], [4, 54, 24, 31, 55, 25], [11, 45, 15, 31, 46, 16],
  [7, 146, 116, 7, 147, 117], [21, 73, 45, 7, 74, 46], [1, 53, 23, 37, 54, 24], [19, 45, 15, 26, 46, 16],
  [5, 145, 115, 10, 146, 116], [19, 75, 47, 10, 76, 48], [15, 54, 24, 25, 55, 25], [23, 45, 15, 25, 46, 16],
  [13, 145, 115, 3, 146, 116], [2, 74, 46, 29, 75, 47], [42, 54, 24, 1, 55, 25], [23, 45, 15, 28, 46, 16],
  [17, 145, 115], [10, 74, 46, 23, 75, 47], [10, 54, 24, 35, 55, 25], [19, 45, 15, 35, 46, 16],
  [17, 145, 115, 1, 146, 116], [14, 74, 46, 21, 75, 47], [29, 54, 24, 19, 55, 25], [11, 45, 15, 46, 46, 16],
  [13, 145, 115, 6, 146, 116], [14, 74, 46, 23, 75, 47], [44, 54, 24, 7, 55, 25], [59, 46, 16, 1, 47, 17],
  [12, 151, 121, 7, 152, 122], [12, 75, 47, 26, 76, 48], [39, 54, 24, 14, 55, 25], [22, 45, 15, 41, 46, 16],
  [6, 151, 121, 14, 152, 122], [6, 75, 47, 34, 76, 48], [46, 54, 24, 10, 55, 25], [2, 45, 15, 64, 46, 16],
  [17, 152, 122, 4, 153, 123], [29, 74, 46, 14, 75, 47], [49, 54, 24, 10, 55, 25], [24, 45, 15, 46, 46, 16],
  [4, 152, 122, 18, 153, 123], [13, 74, 46, 32, 75, 47], [48, 54, 24, 14, 55, 25], [42, 45, 15, 32, 46, 16],
  [20, 147, 117, 4, 148, 118], [40, 75, 47, 7, 76, 48], [43, 54, 24, 22, 55, 25], [10, 45, 15, 67, 46, 16],
  [19, 148, 118, 6, 149, 119], [18, 75, 47, 31, 76, 48], [34, 54, 24, 34, 55, 25], [20, 45, 15, 61, 46, 16],
];

const QRRSBlock = (function () {
  let qrRSBlock = function (totalCount, dataCount) {
      let _this = {};
      return ((_this.totalCount = totalCount), (_this.dataCount = dataCount), _this);
    },
    _this = {},
    getRsBlockTable = function (typeNumber, errorCorrectionLevel) {
      switch (errorCorrectionLevel) {
        case QRErrorCorrectionLevel.L:
          return RS_BLOCK_TABLE[(typeNumber - 1) * 4 + 0];
        case QRErrorCorrectionLevel.M:
          return RS_BLOCK_TABLE[(typeNumber - 1) * 4 + 1];
        case QRErrorCorrectionLevel.Q:
          return RS_BLOCK_TABLE[(typeNumber - 1) * 4 + 2];
        case QRErrorCorrectionLevel.H:
          return RS_BLOCK_TABLE[(typeNumber - 1) * 4 + 3];
        default:
          return;
      }
    };
  _this.getRSBlocks = function (typeNumber, errorCorrectionLevel) {
    let rsBlock = getRsBlockTable(typeNumber, errorCorrectionLevel);
    if (void 0 === rsBlock) throw "bad rs block @ typeNumber:" + typeNumber + "/errorCorrectionLevel:" + errorCorrectionLevel;
    let length = rsBlock.length / 3,
      list = [];
    for (let i = 0; i < length; i += 1) {
      let count = rsBlock[3 * i + 0],
        totalCount = rsBlock[3 * i + 1],
        dataCount = rsBlock[3 * i + 2];
      for (let j = 0; j < count; j += 1) list.push(qrRSBlock(totalCount, dataCount));
    }
    return list;
  };
  return _this;
})();

const qrBitBuffer = function () {
  let _buffer = [],
    _length = 0,
    _this = {};
  _this.getBuffer = function () {
    return _buffer;
  };
  _this.getAt = function (index) {
    return ((_buffer[Math.floor(index / 8)] >>> (7 - (index % 8))) & 1) == 1;
  };
  _this.put = function (num, length) {
    for (let i = 0; i < length; i += 1) _this.putBit(((num >>> (length - i - 1)) & 1) == 1);
  };
  _this.getLengthInBits = function () {
    return _length;
  };
  _this.putBit = function (bit) {
    let bufIndex = Math.floor(_length / 8);
    (_buffer.length <= bufIndex && _buffer.push(0), bit && (_buffer[bufIndex] |= 128 >>> (_length % 8)), (_length += 1));
  };
  return _this;
};

const qrNumber = function (data) {
  let _this = {};
  _this.getMode = function () {
    return 1;
  };
  _this.getLength = function (buffer) {
    return data.length;
  };
  _this.write = function (buffer) {
    let i = 0;
    for (; i + 2 < data.length;) (buffer.put(strToNum(data.substring(i, i + 3)), 10), (i += 3));
    i < data.length &&
      (data.length - i == 1
        ? buffer.put(strToNum(data.substring(i, i + 1)), 4)
        : data.length - i == 2 && buffer.put(strToNum(data.substring(i, i + 2)), 7));
  };
  let strToNum = function (s) {
      let num = 0;
      for (let i = 0; i < s.length; i += 1) num = 10 * num + chatToNum(s.charAt(i));
      return num;
    },
    chatToNum = function (c) {
      if ("0" <= c && c <= "9") return c.charCodeAt(0) - 48;
      throw "illegal char :" + c;
    };
  return _this;
};

const qrAlphaNum = function (data) {
  let _this = {};
  _this.getMode = function () {
    return 2;
  };
  _this.getLength = function (buffer) {
    return data.length;
  };
  _this.write = function (buffer) {
    let i = 0;
    for (; i + 1 < data.length;) (buffer.put(45 * getCode(data.charAt(i)) + getCode(data.charAt(i + 1)), 11), (i += 2));
    i < data.length && buffer.put(getCode(data.charAt(i)), 6);
  };
  let getCode = function (c) {
    if ("0" <= c && c <= "9") return c.charCodeAt(0) - 48;
    if ("A" <= c && c <= "Z") return c.charCodeAt(0) - 65 + 10;
    switch (c) {
      case " ":
        return 36;
      case "$":
        return 37;
      case "%":
        return 38;
      case "*":
        return 39;
      case "+":
        return 40;
      case "-":
        return 41;
      case ".":
        return 42;
      case "/":
        return 43;
      case ":":
        return 44;
      default:
        throw "illegal char :" + c;
    }
  };
  return _this;
};

const qr8BitByte = function (data) {
  let _bytes = qrcode.stringToBytes(data),
    _this = {};
  _this.getMode = function () {
    return 4;
  };
  _this.getLength = function (buffer) {
    return _bytes.length;
  };
  _this.write = function (buffer) {
    for (let i = 0; i < _bytes.length; i += 1) buffer.put(_bytes[i], 8);
  };
  return _this;
};

// Kanji mode needs an SJIS stringToBytes; with the site's default one it always throws.
const qrKanji = function (data) {
  let stringToBytes = qrcode.stringToBytes,
    test = stringToBytes("友");
  if (2 != test.length || ((test[0] << 8) | test[1]) != 38726) throw "sjis not supported.";
  throw "unreachable in this build";
};

// ---------------------------------------------------------------------------------------------
// module 153626: safeColor
export const safeColor = (value, fallback) => (/^#[0-9a-f]{3,8}$/i.test(value) ? value : fallback);

// module 354167: presetString
export function presetString(preset, key, allowed) {
  let value = preset?.[key];
  if ("string" == typeof value) return !allowed || allowed.includes(value) ? value : void 0;
}

// ---------------------------------------------------------------------------------------------
// module 522394: the site's helpers around the library

export class QrTooLongError extends Error {}

export function describePayload(e) {
  if (/^https?:\/\//i.test(e)) return { kind: "url", label: "Link", href: e };
  if (/^mailto:/i.test(e)) return { kind: "email", label: "Email", href: e };
  if (/^tel:/i.test(e)) return { kind: "phone", label: "Phone number", href: e };
  if (/^WIFI:/i.test(e)) {
    let t = e.match(/S:((?:\\.|[^;])*)/)?.[1]?.replace(/\\(.)/g, "$1");
    return { kind: "wifi", label: `Wi-Fi network${t ? ` “${t}”` : ""}` };
  }
  return /^BEGIN:VCARD/i.test(e)
    ? { kind: "vcard", label: "Contact card" }
    : /^geo:/i.test(e)
      ? { kind: "geo", label: "Location" }
      : /^SMSTO:/i.test(e)
        ? { kind: "sms", label: "Text message" }
        : { kind: "text", label: "Text" };
}

export function drawQr(e, t, n, r) {
  let l = t.size + 2 * n.margin;
  ((e.canvas.width = e.canvas.height = l * r), (e.fillStyle = n.bg), e.fillRect(0, 0, l * r, l * r), (e.fillStyle = n.fg));
  for (let l = 0; l < t.size; l++)
    for (let o = 0; o < t.size; o++)
      if (t.dark(l, o)) {
        let t = (o + n.margin) * r,
          a = (l + n.margin) * r;
        n.rounded ? (e.beginPath(), e.arc(t + r / 2, a + r / 2, r / 2, 0, 2 * Math.PI), e.fill()) : e.fillRect(t, a, r, r);
      }
}

export function makeQr(e, t, forcedMask /* TEST HOOK, undefined on the site */) {
  let n = qrcode(0, t);
  n.addData(unescape(encodeURIComponent(e)), "Byte");
  try {
    n.make(forcedMask);
  } catch {
    throw new QrTooLongError("Too much content for a QR code at this error-correction level. Shorten it or lower the level.");
  }
  let r = n.getModuleCount();
  return { size: r, dark: (e, t) => n.isDark(e, t), version: (r - 17) / 4, mask: n.getMaskPattern() };
}

export function qrPayload(e, t) {
  switch (e) {
    case "url":
      return t.url?.trim() ?? "";
    case "text":
      return t.text ?? "";
    case "email": {
      let e = new URLSearchParams();
      (t.subject && e.set("subject", t.subject), t.body && e.set("body", t.body));
      let n = e.toString().replace(/\+/g, "%20");
      return `mailto:${t.to ?? ""}${n ? `?${n}` : ""}`;
    }
    case "phone":
      return `tel:${(t.phone ?? "").replace(/[^\d+]/g, "")}`;
    case "sms":
      return `SMSTO:${(t.phone ?? "").replace(/[^\d+]/g, "")}:${t.message ?? ""}`;
    case "wifi":
      return `WIFI:T:${t.security || "WPA"};S:${(t.ssid ?? "").replace(/([\\;,:"])/g, "\\$1")};${"nopass" === t.security ? "" : `P:${(t.password ?? "").replace(/([\\;,:"])/g, "\\$1")};`}${"true" === t.hidden ? "H:true;" : ""};`;
    case "vcard":
      return [
        "BEGIN:VCARD",
        "VERSION:3.0",
        `N:${(t.last ?? "").replace(/([\\;,:"])/g, "\\$1")};${(t.first ?? "").replace(/([\\;,:"])/g, "\\$1")};;;`,
        `FN:${[t.first, t.last]
          .filter(Boolean)
          .join(" ")
          .replace(/([\\;,:"])/g, "\\$1")}`,
        t.org && `ORG:${t.org.replace(/([\\;,:"])/g, "\\$1")}`,
        t.title && `TITLE:${t.title.replace(/([\\;,:"])/g, "\\$1")}`,
        t.phone && `TEL;TYPE=CELL:${t.phone}`,
        t.email && `EMAIL:${t.email}`,
        t.url && `URL:${t.url}`,
        "END:VCARD",
      ]
        .filter(Boolean)
        .join("\n");
    case "geo":
      return `geo:${t.lat ?? 0},${t.lng ?? 0}`;
  }
}

export function qrSvg(e, t, n = 10) {
  t = { ...t, fg: safeColor(t.fg, "#000000"), bg: safeColor(t.bg, "#ffffff") };
  let r = e.size + 2 * t.margin,
    l = "";
  for (let n = 0; n < e.size; n++)
    for (let r = 0; r < e.size; r++)
      if (e.dark(n, r)) {
        let e = r + t.margin,
          o = n + t.margin;
        l += t.rounded ? `M${e + 0.5},${o}a.5,.5 0 1,1 0,1a.5,.5 0 1,1 0,-1z` : `M${e},${o}h1v1h-1z`;
      }
  return `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 ${r} ${r}" width="${r * n}" height="${r * n}" shape-rendering="${t.rounded ? "auto" : "crispEdges"}"><rect width="100%" height="100%" fill="${t.bg}"/><path fill="${t.fg}" d="${l}"/></svg>`;
}

// ---------------------------------------------------------------------------------------------
// module 781296: the tool component, reduced to its pure parts.

export const KINDS = [
  { value: "url", label: "Link" },
  { value: "text", label: "Text" },
  { value: "wifi", label: "Wi-Fi" },
  { value: "email", label: "Email" },
  { value: "phone", label: "Phone" },
  { value: "sms", label: "SMS" },
  { value: "vcard", label: "Contact" },
  { value: "geo", label: "Location" },
];

export const FIELDS = {
  url: [{ key: "url", label: "URL" }],
  text: [{ key: "text", label: "Text", area: !0 }],
  wifi: [
    { key: "ssid", label: "Network name (SSID)" },
    { key: "password", label: "Password" },
    { key: "security", label: "Security", options: ["WPA", "WEP", "nopass"] },
    { key: "hidden", label: "Hidden network", type: "check" },
  ],
  email: [
    { key: "to", label: "To" },
    { key: "subject", label: "Subject" },
    { key: "body", label: "Message", area: !0 },
  ],
  phone: [{ key: "phone", label: "Phone number" }],
  sms: [
    { key: "phone", label: "Phone number" },
    { key: "message", label: "Message", area: !0 },
  ],
  vcard: [
    { key: "first", label: "First name" },
    { key: "last", label: "Last name" },
    { key: "org", label: "Organization" },
    { key: "title", label: "Job title" },
    { key: "phone", label: "Phone" },
    { key: "email", label: "Email" },
    { key: "url", label: "Website" },
  ],
  geo: [
    { key: "lat", label: "Latitude" },
    { key: "lng", label: "Longitude" },
  ],
};

export const DEFAULT_FIELDS = {
  url: "https://example.com",
  text: "Everything runs in your browser.",
  ssid: "Home Wi-Fi",
  password: "",
  security: "WPA",
  first: "Ada",
  last: "Lovelace",
  lat: "51.5007",
  lng: "-0.1246",
  phone: "+1 415 555 0100",
};

export const DEFAULT_STYLE = { ec: "M", fg: "#111111", bg: "#ffffff", margin: 4, rounded: !1, scale: 16 };

/** The kind the component starts with for a registry preset. */
export function initialKind(preset) {
  return presetString(preset, "kind", KINDS.map((e) => e.value)) ?? "url";
}

/** What the component derives from kind + fields + level: payload, then the QR or an error, and the status line. */
export function componentState(kind, fields, ec, forcedMask) {
  let I = qrPayload(kind, fields);
  let z;
  if (!I.trim()) z = { m: null, error: "Enter some content." };
  else
    try {
      z = { m: makeQr(I, ec, forcedMask), error: null };
    } catch (e) {
      z = { m: null, error: e instanceof QrTooLongError ? e.message : "Couldn’t create the QR code." };
    }
  let status = z.error
    ? { text: z.error, tone: "error" }
    : `Version ${z.m.version} \xb7 ${z.m.size}\xd7${z.m.size} modules \xb7 ${new TextEncoder().encode(I).length} bytes`;
  return { payload: I, m: z.m, error: z.error, status };
}

/** The low-contrast warning: both colours valid #rrggbb and background brightness - foreground brightness < 0.4. */
export function lowContrast(C, L) {
  let p = (e) => {
    let t = parseInt(e.slice(1), 16);
    return ((t >> 16) * 0.299 + ((t >> 8) & 255) * 0.587 + (255 & t) * 0.114) / 255;
  };
  return /^#[0-9a-f]{6}$/i.test(C) && /^#[0-9a-f]{6}$/i.test(L) && p(L) - p(C) < 0.4;
}

/** The "PNG size" slider label. */
export function pngSizeLabel(scale, size, margin) {
  return `${scale * ((size ?? 25) + 2 * margin)}px`;
}

// Tables, exported for the harness (capacity calculations only).
export { RS_BLOCK_TABLE, QRUtil };
