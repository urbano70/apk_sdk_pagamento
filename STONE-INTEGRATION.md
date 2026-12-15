# Integração Stone — estágio inicial

A camada `StonePaymentGateway` foi criada conforme a documentação pública atual do Deeplink Stone:

- URI de pagamento: `payment-app://pay`;
- valor em centavos;
- `editable_amount=0` para impedir alteração do valor fechado pelo backend;
- retorno pelo esquema `fechaconta://pay-response`;
- `MainActivity` configurada com `launchMode=singleTop`;
- resultado de sucesso quando `code=0`;
- ATK, ITK, autorização, bandeira e referência preservados para envio posterior ao backend;
- PAN mascarado e não persistido.

## Próximas integrações

1. Receber do backend uma `PaymentAttempt` criada e validada.
2. Chamar `StonePaymentGateway.startPayment(attempt)`.
3. Processar `onNewIntent` na `MainActivity`.
4. Enviar o resultado idempotentemente a:
   `POST /api/stone-app/payment-attempts/{attemptId}/result`.
5. Adicionar cancelamento e reversão conforme o contrato Stone liberado para o parceiro.
6. Integrar a SDK Stone/Provider apenas se o Deeplink não cobrir a operação necessária.

## Pendências externas

A documentação pública não substitui os artefatos privados da parceria. Antes do build de homologação, confirmar com a Stone:

- versão aprovada da SDK;
- token e URL do PackageCloud, se necessário;
- aplicativos Stone instalados no Sunmi P2-B;
- StoneCode/Sandbox;
- JKS e processo de assinatura;
- roteiro de homologação;
- whitelist de `https://api.fechaconta.app`.

O projeto ainda não deve ser considerado homologado ou pronto para pagamento real sem esses itens e sem teste no P2-B.
