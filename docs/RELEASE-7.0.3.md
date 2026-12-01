# TechRace Flex 7.0.3 — alarme de temperatura em reprodução normal

- Retorna o controle de temperatura para 0..100%, com MediaPlayer normal. Remove completamente LoudnessEnhancer, ganho digital extra e alteração do volume de alarme do Android.
- Valores salvos acima de 100% são migrados para 100%. Mantém limites, sons personalizados, ativação e volume independente do RPM.
- Mantém a opção de reduzir temporariamente a música durante o aviso e restaurá-la ao terminar. A redução começa somente após o player iniciar. O fluxo de alarme não é aumentado nem reduzido pelo app.
- Mantém avisos de temperatura por 10 segundos, repetidos a cada minuto enquanto houver leituras atuais acima do limite. Sem alterações no Turbo Virtual, EEPROM ou layout.
- Corrige uma falha na prévia: leituras de temperatura abaixo do limite ou ausência de telemetria não interrompem mais o botão Testar som de Temperatura. A prévia continua limitada a 10 segundos e para ao fechar a tela, parar o som ou sair do app.

## Teste na multimídia
1. Instale como atualização; valores antigos de 101..200% passam para 100%.
2. Em Configurações → Alarmes de temperatura e RPM, teste o som de temperatura com motor frio e volume normal.
3. Com música, compare com a opção Reduzir música ativada/desativada. O volume deve voltar ao terminar o aviso.
4. Se ainda não tocar, observe se aparece mensagem de falha de áudio ou acesso ao som. A compatibilidade física com esta multimídia ainda precisa ser confirmada no aparelho.
