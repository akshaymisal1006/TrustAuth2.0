# RSA Keys for JWT Signing

Generate keys for local development:

```bash
openssl genrsa -out private.pem 2048
openssl rsa -in private.pem -pubout -out public.pem
```

**NEVER commit real keys to git.**
