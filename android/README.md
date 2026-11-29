# Сертификат подписи Wynd Push

Файл `wynd-push.cert.pem` — открытая часть ключа с alias `wynd-push` из
keystore владельца. «Подпись» сверяет с ним подписанный APK перед публикацией.
В тег `push-vX.Y.Z` файл должен попасть до подписания.

Экспорт (пароль keystore в stdin, не в аргументах):

```sh
keytool -exportcert -rfc -alias wynd-push -keystore <keystore.p12> \
  -storetype PKCS12 -file android/wynd-push.cert.pem
```

Сам keystore и пароль в репозиторий не попадают.
