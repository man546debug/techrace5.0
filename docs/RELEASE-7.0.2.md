# TechRace Flex 7.0.2 — assobio aprovado e alívio responsivo

- Novo assobio original: timbre C aprovado pelo usuário, com frequências 22% mais agudas. Ruído de ar filtrado e ressonância difusa substituem o antigo conjunto de senóides que lembrava interferência elétrica.
- O arquivo incorporado é um loop PCM periódico de 6 segundos, sem aceleração ou queda de volume gravadas. Ele repete continuamente: não existe limite de 8 segundos no funcionamento real. Duração, intensidade e frequência continuam sob controle da telemetria; a amostra de 8 segundos servia apenas para escolher o timbre.
- Frequência progressiva ajustada à faixa da prévia aprovada. O modelo continua combinando RPM, MAP estimado e tempo de injeção.
- Caminho rápido do alívio: após carga anterior confirmada e enchimento suficiente, queda forte da injeção junto com queda de MAP dispara o efeito na primeira leitura válida que confirma os dois sinais. Não espera pela mediana/suavização do MAP nem pelo esvaziamento virtual.
- Quando o MAP chega atrasado, duas leituras de injeção reduzida confirmam a retirada, sem exigir a queda filtrada do MAP. Um pico isolado somente de RPM, MAP ou injeção não dispara o alívio.
- Ao retirar o pé, o assobio reduz rapidamente com rampa suave e dá espaço à válvula. Uma nova aceleração retoma o enchimento; permanece a confirmação de carga anterior, histerese e intervalo mínimo entre espirros.
- Efeitos curtos originais da válvula pré-carregados ao ativar o Turbo Virtual para evitar o atraso de carregamento no primeiro disparo. O som da válvula escolhido pelo usuário permanece o mesmo.
- Alarmes, configurações da ECU, arquivos personalizados, leitura/gravação da EEPROM e layout preservados.

## Teste
1. Atualize a versão anterior sem limpar os dados.
2. Em Configurações → Turbo Virtual, use **Usar áudio original de assobio** se houver um assobio personalizado selecionado. O arquivo personalizado existente não é substituído automaticamente.
3. Confira o novo timbre no botão de teste. Ative o recurso e acelere sob carga por tempo suficiente para encher o indicador virtual. O assobio deve continuar enquanto essa condição durar, inclusive além de 8 segundos.
4. Retire o acelerador: quando a ECU informar a queda correspondente, o assobio deve diminuir e o alívio tocar prontamente. Retome a aceleração para rearmar.

A latência mínima ainda depende do intervalo de leitura da ECU e do áudio da multimídia. Não há sinal direto do pedal/TPS no protocolo atual; a detecção usa injeção e MAP. Áudio personalizado da válvula pode ter silêncio inicial ou demora de preparação próprios; efeitos originais usam SoundPool pré-carregado. O novo assobio é síntese original CC0, reproduzível por tools/generate_approved_whistle.py.
