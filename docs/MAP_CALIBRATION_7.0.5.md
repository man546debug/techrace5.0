# TechRace 7.0.5 — preenchimento simplificado

Configurações → Calibração do MAP.

1. Com a leitura estável, copie os volts do painel do TechRace para “Volts no TechRace (V)”.
2. Na mesma condição do motor, copie a pressão absoluta do coletor indicada pelo scanner OBD para “Pressão no scanner OBD (mbar)”.
3. Repita em outra pressão estável, suficientemente afastada, e salve. Não é preciso atingir 500 ou 1000 mbar exatos.
4. Para uma terceira medição, marque “Usar terceira medição (opcional)” e substitua ambos os valores sugeridos por leituras reais.

Na primeira abertura os campos já mostram sugestões calculadas pela escala anterior, identificadas como estimativas. Abrir ou cancelar não altera a calibração. Os dois pares iniciais ficam em 30% e 95% da escala anterior; o terceiro sugerido é intermediário e vem desativado. Sem calibração anterior específica, isso resulta em 0,75 V/300 mbar, 2,375 V/950 mbar e um par intermediário opcional. Não são medições do veículo. Substitua os dois pares obrigatórios antes de calibrar. Quando houver pares salvos, são preservados e exibidos sem substituição por sugestões.

Dados do scanner em bar: multiplique por 1000; em kPa: multiplique por 10. Use pressão absoluta, não pressão relativa. Não presuma 1000 mbar para a atmosfera nem tente produzir 0 mbar absolutos.

A conversão matemática, a persistência, o layout do painel, os alarmes e o gerenciamento da ECU permanecem os da 7.0.4. Detalhes técnicos foram movidos para um botão na tela. A opção de terceira medição é explícita; desmarcada, seus campos são ignorados ao salvar.
