# Treino Guiado (Android)

App que lê o treino do dia (texto como o do TrainingPeaks), separa as etapas e avisa
cada troca com **bipe, voz e vibração, mesmo com a tela desligada**.

## Gerar o APK pelo GitHub (grátis, sem instalar nada)

1. Crie uma conta em github.com (se ainda não tiver) e um repositório novo, por exemplo `treino-guiado`.
2. No repositório, toque em **Add file → Upload files** e envie **todo o conteúdo desta pasta**
   (inclusive a pasta `.github`). Confirme com **Commit changes**.
3. Abra a aba **Actions**: o fluxo "Gerar APK" roda sozinho (uns 4 minutos).
4. Quando terminar, vá em **Releases** (na página inicial do repositório) e baixe `TreinoGuiado.apk`.
5. No celular, abra o arquivo e permita "instalar apps desta fonte".

## Primeiro uso

- Permita as **notificações** quando o app pedir.
- Toque no aviso amarelo para liberar a **bateria sem restrição**.
- Em Samsung: Configurações → Aplicativos → Treino Guiado → Bateria → **Sem restrições**.

## Formato do treino

```
Aquecimento: 5 min em Z1 + 10 min em Z2.
Principal: 4 × (1 min em Z2 a 100–110 rpm + 1 min em Z1, cadência livre) + 6 × (2 min em Z4 + 3 min em Z1) + 2 min em Z2.
Desaquecimento: 10 min em Z1.
Comentário técnico: ...
```

Aceita `min`, `s`, `h`, zonas `Z1`–`Z7`, cadência em `rpm` e repetições `N × ( ... )` ou `N x ( ... )`.

## Avisos

- Início de cada etapa: bipe longo + vibração + voz ("Zona 4, 2 minutos").
- 10 s antes de trocar: voz com a próxima etapa.
- Últimos 3 s: bipes curtos de contagem.
- **Com fone** (com fio ou Bluetooth): os avisos saem só no fone, no volume de mídia, e a música abaixa enquanto o app fala.
- **Sem fone**: os avisos usam o canal de alarme e tocam no alto-falante mesmo com o celular no silencioso.
- Pausar, pular e parar também pela notificação.
