# TechRace 7.0.4 — calibração do MAP por referência

Configurações → Calibração do MAP recebe dois ou três pares de tensão **exibida pelo TechRace** em volts e pressão absoluta indicada pelo scanner OBD em mbar. Os campos aceitam vírgula ou ponto decimal. Não preencher com tensão do scanner OBD ou diretamente medida no sensor: a aquisição do módulo TechRace pode ter outra escala.

Use condições estáveis, em local ventilado, com o carro parado. Registre primeiro uma condição estável de marcha lenta; registre outra pressão suficientemente afastada sob condição estável e segura; um terceiro ponto intermediário é opcional. Para motor desligado/ignição ligada, use a pressão atmosférica realmente indicada pelo scanner, somente se ambos os equipamentos estiverem fornecendo leitura válida. O TechRace alimentado pelo bico pode não funcionar nessa condição. Não presuma 1000 mbar na atmosfera, nem tente produzir 0 mbar absolutos. Não desconecte sensores nem force o motor para obter pontos exatos.

Os dois primeiros pontos são obrigatórios; deixe os dois campos do terceiro vazios para usar apenas dois. Ordem de entrada livre, ordenada por tensão ao salvar. Pontos precisam crescer em tensão e pressão; 0..2,5 V, 0..1200 mbar, separação entre pontos >=0,02 V e >=1 mbar, intervalo total >=0,1 V. Dados inválidos não substituem os anteriores.

Com três pontos, interpolação linear em dois trechos; com dois, reta única. Fora dos pontos, extrapolação pelo segmento extremo, limitada a 0..1200 mbar. A precisão depende das medições e não foi validada em veículo. Um terceiro ponto ruidoso pode piorar a leitura. Se a tensão saturar e não variar com a pressão, esta calibração não recupera a informação perdida.

A escala calibrada é compartilhada pelo mostrador e Turbo Virtual. Não altera tensão bruta, CSV/PDF, EEPROM, alarmes ou layout. A calibração é persistida separadamente e não é apagada ao restaurar o Turbo Virtual. Sem pontos salvos válidos, preserva-se a escala anterior do usuário, ou a estimativa padrão 0..2,5 V → 0..1000 mbar. “Usar escala anterior” remove apenas os pontos após confirmação.

Ao testar, confira os pontos gravados, depois uma quarta condição estável não usada na calibração. Compare TechRace e scanner OBD. Preserve a alternância V ↔ mbar por toque. Esta versão não altera nem resolve por si só a investigação pendente de retenção da partida a frio na EEPROM.
