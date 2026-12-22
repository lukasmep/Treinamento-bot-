# TreinaBot (Android / Kotlin)

Bot de Acessibilidade com HUD flutuante para automatizar treinamentos por eliminação (A → B → C → D), salvando automaticamente o gabarito das questões corretas até atingir **100%**.

## Como compilar o APK pelo GitHub Actions (direto do celular)

1. Crie um novo repositório no GitHub (ex: `TreinaBot`).
2. Descompacte este ZIP e envie todos os arquivos mantendo a estrutura de pastas (incluindo `.github/workflows/build.yml`).
3. Vá na aba **Actions** do repositório → selecione **Build TreinaBot APK** → clique em **Run workflow** (ou aguarde o build automático do push).
4. Ao finalizar (verde), baixe o artefato **`TreinaBot-debug-apk`**, descompacte e instale o `app-debug.apk`.

## Como configurar no Android (Xiaomi / Poco)

1. Abra o **TreinaBot** e ative a permissão de **Sobreposição (HUD)**.
2. Se o Android bloquear a Acessibilidade por "Configuração restrita", toque em **Abrir Info do App** → menu `⋮` no canto superior direito → **Permitir configurações restritas**.
3. Volte e ative **TreinaBot Acessibilidade**.
4. Abra o app de treinamentos da empresa, escolha o modo (**1 Teste** ou **Todos Pendentes**) no HUD flutuante e toque em **▶ Iniciar**.
