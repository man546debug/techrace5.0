# TechRace Flex 6.0.6 — Turbo Virtual e integridade da EEPROM

## Ajustes da ECU
- Ajustes abre somente após duas leituras válidas concordantes da EEPROM (25 bytes, função e CRC conferidos). Não usa rascunho/default do telefone.
- Novo botão **Reler EEPROM da central** descarta edições após confirmação e recarrega a central.
- Campos não editados mantêm os bytes originais; não são regravados por arredondamento de °C, RPM ou tempo Lambda.
- Antes da gravação, lê novamente a central. Alteração concorrente no mesmo campo bloqueia a escrita. Alterações em outros campos são preservadas.
- Grava somente endereços editados (palavras de 16 bits juntas). Preserva calibração MAP/RPM, MIX e bytes reservados.
- Confirma ACK e faz duas releituras de verificação. Falha parcial nunca recebe mensagem de sucesso. Sem repetição automática de escrita.
- Reconectar ou perder conexão invalida a sessão de edição.

## Alarmes
- Áudios enviados pelo usuário incorporados: `alarm_temperature.mp3` e `alarm_rpm.mp3`.
- Preferências/arquivos personalizados existentes são preservados; **Usar som padrão** restaura o respectivo áudio incorporado.
- Volumes separados preservados. RPM continua exigindo **mais de 1 segundo** acima do limite.
- Início/preparo/reprodução do alarme silencia o Turbo Virtual; término libera retomada suave.

## Turbo Virtual — Configurações > Turbo Virtual
- Desativado por padrão; funciona offline, em primeiro plano e somente com telemetria real.
- Assobio contínuo com AudioTrack PCM, interpolação de frequência, rampa de ganho; não reinicia por leitura.
- Variável `turboVirtualBoost` 0..100% com RPM, MAP estimado e tempo de injeção. Mediana de 3 leituras, suavização, inércia configurável.
- Carga anterior por 600 ms e enchimento mínimo de 12% armam o alívio; queda confirmada do MAP e intervalo mínimo limitam disparos.
- Quatro efeitos curtos originais, SoundPool: Pshhhh, Flutter, agudo estilo SSQV e esportivo curto. Não são gravações de marcas.
- Assobio e espirro aceitam áudio personalizado, importado para armazenamento interno. Mesmas alternativas de seletor da versão funcional: Documents, GetContent, Pick e lista MediaStore do aparelho.
- Volumes, limites, sensibilidade, intensidade, enchimento/redução, intervalo, modelo, calibração de MAP e indicador opcional persistem localmente.
- Indicador opcional ocupa parte do cabeçalho do histórico; não remove RPM/economia ou instrumentos.
- Falha de leitura, dados inválidos, desconexão, troca de rota de áudio e segundo plano interrompem o efeito. São necessárias novas leituras consistentes para retomar.
- Não escreve na central nem modifica leituras, filtros ou histórico dos instrumentos originais.

## Como testar com o veículo
1. Instale como atualização da 6.0.5. Pare o veículo para configurar.
2. Em Ajustes, confira os valores lidos; use **Reler EEPROM**. Altere apenas um campo necessário, grave e confira o relatório de releitura. Saia/reabra, e repita após reiniciar a central. O aplicativo não pode garantir retenção física da EEPROM após corte de energia sem esse teste real.
3. Em Alarmes, teste cada som incorporado e o volume independente; sons personalizados anteriores continuam selecionados.
4. Em Turbo Virtual, teste os botões de áudio com o carro parado. Ative o simulador e, se desejar, a barra de SIMULAÇÃO.
5. Padrões: início 1500 RPM, MAP estimado mínimo 750 mbar, volumes 50%, enchimento 900 ms, redução 600 ms, intervalo 1500 ms.
6. Em condição segura, compare aceleração com e sem carga; o assobio deve depender dos dois parâmetros. Após aceleração sustentada, retire o acelerador e confira um único alívio. O comportamento depende do intervalo de leitura da ECU.
7. Teste o alarme pelo botão de prévia enquanto o efeito toca: o turbo deve silenciar e depois retomar. Desconecte a ECU: o efeito deve desaparecer.
8. Feche/reabra a multimídia e confira persistência. Para desativar, use a chave Turbo Virtual; restaurar fábrica afeta apenas o simulador.

## Limitações e licenças
- O protocolo atual só expõe **MAP em volts**, sem função documentada de pressão, TPS ou pressão atmosférica. A escala padrão **0..2,5 V → 0..1000 mbar é estimativa ajustável**, não medição calibrada. Som/limiares precisam de ajuste para cada sensor. O painel original em volts é preservado. Não há indicação de boost real.
- Não é um turbo físico e não altera desempenho ou injeção. Sem leituras em segundo plano.
- Sem teste físico nesta multimídia: latência/roteamento/mixagem com música dependem do Android do fabricante. Usa saída de mídia sem tomar foco exclusivo; os alarmes mantêm seu próprio foco de áudio.
- Áudio externo em loop pode ter cortes inerentes ao arquivo/decodificador; o loop original PCM é periódico e contínuo.
- Reprodução depende do volume de mídia do aparelho; alarmes continuam no fluxo de alarme. Permissão de áudio só é solicitada ao listar arquivos externos.
- Efeitos `turbo_*.wav`: síntese original, CC0-1.0, reproduzível por `tools/generate_turbo_audio.py` (NumPy). Os dois arquivos de alarme foram fornecidos pelo usuário para incorporação; não são abrangidos pela licença CC0 dos efeitos gerados.
- API nativa: https://developer.android.com/reference/android/media/AudioTrack e https://developer.android.com/reference/android/media/SoundPool
