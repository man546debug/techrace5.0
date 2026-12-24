# TechRace Flex 8.0 — inicialização e segundo plano

Em Configurações, use “Iniciar com o Android” ou “Iniciar minimizado” para abrir a tela com dois interruptores independentes e persistentes. Ambos vêm desativados até o usuário escolher. A configuração de reconexão e o último leitor autorizado são preservados.

- Iniciar com o Android: recebe BOOT_COMPLETED após o desbloqueio e inicia um serviço de dispositivo conectado, sem abrir diálogos de permissão em segundo plano. Na falta de autorização Bluetooth/USB, deixa um aviso para abrir o painel.
- Iniciar minimizado: na abertura pelo ícone ou no boot, inicia o monitoramento sem mostrar o painel. A notificação sempre abre o painel e também oferece Encerrar. Se faltar permissão necessária para o serviço ou se as notificações estiverem desativadas, a abertura manual mostra o painel para permitir a autorização/configuração.
- Ao abrir outro aplicativo, voltar ao launcher ou recriar a tela, a mesma sessão e o mesmo executor serial continuam no serviço. Não existem dois leitores concorrentes. O histórico da sessão, a confirmação de RPM por mais de 1 segundo e o estado dos alarmes não dependem da tela.
- O serviço lê somente READ_LIVE_10. Reconecta apenas ao leitor salvo e autorizado e respeita a pausa de leitura, a desconexão manual e a opção Reconexão automática. Não solicita pareamento nem grava EEPROM em segundo plano.
- Ajustes/programações de ECU exigem a tela ativa. Sair dela cancela os próximos passos, invalida o snapshot e pede revisão ao retornar; uma gravação já enviada ao módulo não pode ser desfeita. Comandos interrompidos não são repetidos automaticamente.
- O serviço usa notificação persistente de baixa prioridade e um bloqueio parcial de CPU apenas enquanto há conexão e leitura ativa. Encerrar fecha a conexão, libera áudio e CPU e cancela a continuação do serviço; as preferências de boot não são apagadas.

## Limites do Android

Android 10+ pode impedir que o painel apareça sozinho depois do boot. Sem autorização especial já existente, a implementação respeita essa regra e oferece a abertura por notificação. Não usa overlays, tela cheia de alarme, acessibilidade ou root para forçar a abertura.

Android 14+ exige autorização de dispositivo conectado para iniciar este tipo de serviço. Autorize o leitor uma vez no painel. Permissões USB podem expirar ao remover/reiniciar o dispositivo. Android 13+ permite negar notificações, mas isso dificulta abrir/parar pela notificação; há acesso às configurações do aplicativo na tela de inicialização.

Fabricantes podem exigir liberar “inicialização automática” ou “bateria sem restrições” no Android da multimídia. “Forçar parada” impede o boot automático até o usuário abrir o app novamente. Suspensão rápida da multimídia nem sempre corresponde a um boot completo; o monitoramento/reconexão é retomado quando o processo ainda existe, mas não é possível garantir eventos proprietários de cada fabricante.

## Validação no veículo

1. Instale como atualização, autorize notificações, conecte ao leitor correto e confirme uma leitura real.
2. Em Configurações, salve os dois interruptores conforme sua preferência.
3. Abra outro aplicativo por pelo menos dois minutos; volte pela notificação. Confira que o histórico recebeu leituras durante o período.
4. Teste os avisos com limites temporários seguros e restaure seus valores habituais; o alarme RPM continua exigindo mais de 1 segundo.
5. Reinicie a multimídia completamente e confira o início automático/minimizado. Se necessário, libere a execução nas opções do fabricante.
6. Desligue e religue o módulo: com reconexão automática ativa, confirme a recuperação sem reenvio de ajustes.
7. Use Encerrar na notificação e confira a desconexão. Abrir o painel e conectar manualmente permite iniciar outra sessão.

Mantidos o assobio e o arquivo Natural aprovado, as calibrações MAP, os volumes e sons personalizados, as exportações, o layout do dashboard e as proteções de leitura/gravação da EEPROM. Não foi adicionada integração com alarme ou bloqueador de veículo.
