package com.orvex.instalador;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;

public final class DeviceKey {
    private static final String ANDROID_KEYSTORE = "AndroidKeyStore";
    private static final String ALIAS = "ORVEX_DEVICE_P256_V1";

    private DeviceKey() { }

    private static KeyPair getOrCreate(Context context) throws Exception {
        KeyStore ks = KeyStore.getInstance(ANDROID_KEYSTORE);
        ks.load(null);
        if (ks.containsAlias(ALIAS)) {
            java.security.PrivateKey privateKey = (java.security.PrivateKey) ks.getKey(ALIAS, null);
            java.security.cert.Certificate cert = ks.getCertificate(ALIAS);
            return new KeyPair(cert.getPublicKey(), privateKey);
        }

        KeyPairGenerator generator = KeyPairGenerator.getInstance(
                KeyProperties.KEY_ALGORITHM_EC, ANDROID_KEYSTORE);
        KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY)
                .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                .setDigests(KeyProperties.DIGEST_SHA256)
                .setUserAuthenticationRequired(false)
                .build();
        generator.initialize(spec);
        return generator.generateKeyPair();
    }

    public static String getPublicKeyPem(Context context) throws Exception {
        byte[] der = getOrCreate(context).getPublic().getEncoded();
        String body = Base64.encodeToString(der, Base64.NO_WRAP);
        StringBuilder wrapped = new StringBuilder();
        for (int i = 0; i < body.length(); i += 64) {
            wrapped.append(body, i, Math.min(i + 64, body.length())).append('\n');
        }
        return "-----BEGIN PUBLIC KEY-----\n" + wrapped + "-----END PUBLIC KEY-----\n";
    }

    public static String sign(Context context, byte[] message) throws Exception {
        KeyPair pair = getOrCreate(context);
        Signature signer = Signature.getInstance("SHA256withECDSA");
        signer.initSign(pair.getPrivate());
        signer.update(message);
        return Base64.encodeToString(signer.sign(), Base64.NO_WRAP);
    }
}
