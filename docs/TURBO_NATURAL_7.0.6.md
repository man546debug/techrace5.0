# TechRace 7.0.6 — espirro Natural aprovado

O modelo incorporado de índice 0 passa a usar exatamente o arquivo Turbo_Voz_Natural.wav escolhido pelo usuário, sem refiltragem, mudança de tom, corte ou nova síntese. Nome no seletor: “Natural • áudio aprovado”. Assobio, acionamento por injeção/MAP, prioridade dos alarmes, volumes, calibração MAP e EEPROM não foram alterados.

Arquivo: app/src/main/res/raw/turbo_natural.wav. Fonte enviada pelo usuário e tratada na outra conversa; não é gravação de uma válvula física. PCM16 mono, 48000 Hz, 1,7000208 s. SHA-256: 2d9a5086ab7026bc4dbcdddd4992785ac4247960c745b0bc267540394b1b4cfb.

Na primeira abertura após esta atualização, a seleção incorporada passa uma única vez para Natural. Uma seleção explícita de áudio personalizado é preservada. Outras escolhas futuras continuam salvas normalmente. Os outros modelos incorporados permanecem disponíveis; o modelo natural é carregado no SoundPool e tocado uma vez por evento, sem loop, em velocidade 1x.

Instale sobre a versão anterior. Em Configurações → Turbo Virtual, selecione Natural • áudio aprovado e use Testar espirro para ouvir sem conexão. A avaliação no veículo ainda é necessária; o teste em bancada não valida latência e comportamento acústico na multimídia.
