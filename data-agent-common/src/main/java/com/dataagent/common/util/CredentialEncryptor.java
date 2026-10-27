package com.dataagent.common.util;

import com.dataagent.common.exception.BizException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.encrypt.Encryptors;
import org.springframework.security.crypto.encrypt.TextEncryptor;
import org.springframework.stereotype.Component;

@Component
public class CredentialEncryptor {

    private final TextEncryptor encryptor;

    /**
     * 使用配置的密码与盐值初始化文本加密器。
     *
     * @param password 加密密码，至少 16 字符
     * @param salt     十六进制盐值，至少 8 字符
     */
    public CredentialEncryptor(@Value("${data-agent.security.encrypt-password:}") String password,
                             @Value("${data-agent.security.encrypt-salt:}") String salt) {
        if (password == null || password.length() < 16) {
            throw new BizException("data-agent.security.encrypt-password must be at least 16 characters");
        }
        if (salt == null || salt.length() < 8) {
            throw new BizException("encrypt salt must be at least 8 hex chars");
        }
        this.encryptor = Encryptors.text(password, salt);
    }

    /**
     * 加密明文凭证，空值原样返回。
     *
     * @param plain 明文
     * @return 密文
     */
    public String encrypt(String plain) {
        if (plain == null || plain.isBlank()) {
            return plain;
        }
        return encryptor.encrypt(plain);
    }

    /**
     * 解密密文凭证，空值原样返回。
     *
     * @param cipher 密文
     * @return 明文
     */
    public String decrypt(String cipher) {
        if (cipher == null || cipher.isBlank()) {
            return cipher;
        }
        return encryptor.decrypt(cipher);
    }
}
