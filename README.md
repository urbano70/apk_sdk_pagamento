# FechaConta POS — APK Android Stone

Aplicativo Android nativo para uso no terminal Stone Sunmi P2-B. O APK conecta o terminal ao backend do FechaConta PDV e atende inicialmente o fluxo de garçons.

## Escopo atual

- ativação do terminal por QR Code temporário e de uso único;
- persistência e restauração da sessão do terminal;
- login de garçom por PIN de quatro dígitos;
- sessão específica do usuário;
- abas de Mesas e Comandas;
- lista de contas com pagamento pendente;
- consulta de itens e valor oficial;
- atualização manual da lista;
- escolha de crédito, débito ou PIX;
- criação de tentativa de pagamento no backend;
- módulo isolado `StonePaymentGateway` para a integração Stone;
- interface preparada para comprovante e impressão.

O fluxo de entregadores, o retorno final da transação Stone e a integração nativa de impressão ainda são etapas posteriores.

## Requisitos locais

- Android SDK;
- Android SDK Platform 35;
- Build Tools;
- JDK 17 ou superior;
- terminal Android compatível com o contrato Stone para testes transacionais.

O projeto inclui o Gradle Wrapper. Não é necessário instalar o Gradle globalmente.

## Build de debug

No diretório raiz do projeto:

```bash
JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64 \
PATH="$JAVA_HOME/bin:$PATH" \
./gradlew assembleDebug
```

O APK será gerado em:

```text
app/build/outputs/apk/debug/app-debug.apk
```

Arquivos de build, APKs, caches, `local.properties` e chaves de assinatura não são versionados.

## Backend utilizado

O APK aponta para:

```text
https://api.fechaconta.app
```

Endpoints utilizados:

```text
POST /api/stone-terminals/activate
GET  /api/stone-terminals/me
POST /api/stone-terminals/login
GET  /api/stone-terminals/work-items
GET  /api/stone-terminals/work-items/:orderId
POST /api/stone-terminals/payment-attempts
```

O backend é a autoridade para empresa, terminal, usuário, permissões, pedidos, valores e tentativas de pagamento. O APK não contém Secret Key nem credenciais administrativas.

## Segurança

O QR Code de ativação é temporário e de uso único. O APK não deve armazenar PIN, PAN completo, CVV ou credenciais permanentes. O valor do pagamento deve ser retornado pelo backend e não pode ser editado no terminal.

## Integração Stone

A integração de pagamento está isolada em `StonePaymentGateway.kt`. A chamada nativa deve ser ativada somente depois da confirmação do contrato oficial Stone para o Sunmi P2-B, incluindo parâmetros de Deeplink ou SDK, retorno da transação, cancelamento e reversão.

O projeto ainda não é um APK homologado ou pronto para produção.
