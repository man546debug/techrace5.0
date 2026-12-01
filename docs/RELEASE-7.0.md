# TechRace Flex 7.0

- Toque no quadro MAP para alternar **Volts ↔ mbar**. A unidade fica salva no aparelho.
- O quadro mantém posição, dimensões, cores e tipografia. Nenhum instrumento ou botão foi adicionado, removido ou reposicionado.
- Em mbar, o subtítulo informa **Estimado**. A conversão usa a escala já ajustável em **Configurações → Turbo Virtual → calibração MAP** e funciona mesmo com o Turbo Virtual desligado.
- Fórmula atual: `1000 × (V − V0) / (V1000 − V0)`, limitada ao intervalo 0..1200 mbar. Escala padrão estimativa: 0..2,5 V → 0..1000 mbar.
- O ponto informado de 2,49 V em pressão atmosférica não é automaticamente tratado como 1000 mbar: a pressão atmosférica absoluta correspondente e um segundo ponto são necessários para validar a escala.
- A alternância afeta somente o quadro MAP; histórico gráfico geral, CSV, PDF, valores brutos, EEPROM, alarmes e cálculo do Turbo Virtual permanecem como na 6.0.6. O minigráfico do quadro mantém sua tendência original em volts.
- Mantém todas as funções da 6.0.6, inclusive os áudios incorporados e a revisão da leitura/gravação da EEPROM.
- Testes verificam toque, cancelamento/arraste, persistência, conversão ajustável e identidade de todos os pixels fora do quadro MAP em quatro resoluções.
