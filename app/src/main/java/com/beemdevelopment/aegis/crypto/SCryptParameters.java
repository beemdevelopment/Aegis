package com.beemdevelopment.aegis.crypto;

import java.io.Serializable;

public class SCryptParameters implements Serializable {
    private int _n;
    private int _r;
    private int _p;
    private byte[] _salt;

    public SCryptParameters(int n, int r, int p, byte[] salt) {
        _n = n;
        _r = r;
        _p = p;
        _salt = salt;
    }

    /**
     * Reports whether SCrypt accepts these parameters. It throws an
     * IllegalArgumentException if it's called with any others.
     */
    public boolean isValid() {
        if (_n <= 1 || Integer.bitCount(_n) != 1) {
            return false;
        }
        if (_r < 1 || (_r == 1 && _n >= 65536)) {
            return false;
        }
        return _p >= 1 && _p <= Integer.MAX_VALUE / (128L * _r * 8);
    }

    public byte[] getSalt() {
        return _salt;
    }

    public int getN() {
        return _n;
    }

    public int getR() {
        return _r;
    }

    public int getP() {
        return _p;
    }
}
