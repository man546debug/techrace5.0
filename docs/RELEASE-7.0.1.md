# TechRace Flex 7.0.1

## Alarme de temperatura
- Aviso imediato acima do limite e novo aviso a cada 60 segundos, enquanto houver leituras reais atuais acima do limite. Sem repetição a partir de um valor antigo/desconectado.
- Cada aviso toca por 10 segundos; áudios curtos ficam em loop durante essa janela. A leitura cair ao limite ou abaixo interrompe o aviso e cancela a repetição nessa condição. Rearme imediato continua exigindo queda de 3 °C.
- Volume de temperatura 0..200%; RPM mantém seu volume independente 0..100% e confirmação por mais de 1 segundo.
- Até 100%, ganho normal do player. Acima de 100%, LoudnessEnhancer na sessão do alarme solicita amplificação digital: 150% ≈ +3,52 dB; 200% ≈ +6,02 dB. Isso não equivale ao dobro do volume percebido e não ultrapassa a potência física do amplificador.
- Acima de 100%, o app solicita temporariamente o volume máximo do fluxo de alarme do Android.
- Nova opção (ativada por padrão): reduzir música a cerca de 20% do índice de volume durante o aviso de temperatura. O volume é restaurado ao terminar, cancelar, falhar ou sair do app, se ainda estiver no nível ajustado pelo aviso. Mudanças de volume feitas durante o aviso são preservadas quando detectáveis.
- Sem atenuação pelo fluxo de música se o aparelho aparentar compartilhar esse controle com o alarme. Continua usando o foco de áudio do Android e silenciando o Turbo Virtual.
- Hardware/firmware com volume fixo, rádio externo ao mixer Android ou sem LoudnessEnhancer podem limitar ganho e redução de outros sons. Nesses casos o app mantém a reprodução normal, e avisa se o ganho extra não estiver disponível.
- Arquivos de áudio personalizados, volume anterior (até 100%) e limites são preservados. Nenhuma mudança de layout do dashboard ou de comunicação/gravação da ECU.

## Testar na multimídia
1. Abra Configurações → Alarmes de temperatura e RPM, ajuste o volume de temperatura e teste o som.
2. Com música, confira a redução temporária e o retorno do volume após 10 segundos. Compare 100%, 150% e 200%.
3. Para testar a repetição sem aquecer o motor de propósito, coloque provisoriamente o limite abaixo da temperatura real, com o veículo parado. Espere 60 segundos entre os inícios dos avisos. Depois restaure o limite desejado.
4. Confira que a repetição para ao desativar o alarme ou perder a conexão. Mantenha o app em primeiro plano.

Referências de implementação Android:
- https://developer.android.com/reference/android/media/audiofx/LoudnessEnhancer
- https://developer.android.com/reference/android/media/AudioManager
