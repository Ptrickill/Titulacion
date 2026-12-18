# Validación clínica

Valores de referencia y catálogos clínicos que usa Rehab Elite y que **la clínica debe validar** antes de usarlos con pacientes reales. Cada uno indica su fuente, dónde vive en el código y la columna "Validado por la clínica", que llena el fisioterapeuta responsable de la clínica (Sí/No y fecha).

> **Alcance.** El sistema registra y calcula; no diagnostica. Los rangos normales, las bandas, los umbrales y los catálogos son una ayuda para el fisioterapeuta, tomados de fuentes publicadas o definidos por el proyecto. Si la clínica cambia un valor, el cambio se hace en el código (o en `application.yml`, donde se indica) y se registra aquí.

Se completa con cada parte del sprint 5. MEJ-08 (Jira RHE-94) agregó las secciones 1 a 9, MEJ-09 (Jira RHE-95) la 10 (mapa corporal) y MEJ-10 (Jira RHE-96) la 11 (sesiones SOAP y reevaluaciones). MEJ-11 y MEJ-12 agregarán lo que corresponda, como la matriz de contraindicaciones por equipo.

## 1. Rangos articulares normales (goniometría)

Fuente: American Academy of Orthopaedic Surgeons (AAOS), *The Clinical Measurement of Joint Motion* (Greene y Heckman, 1994). Código: `ExaminationCatalog.RomMovement`.

| Región | Movimiento | Normal | Validado por la clínica (Sí/No, fecha) |
|---|---|---|---|
| Columna cervical | Flexión | 45° | |
| Columna cervical | Extensión | 45° | |
| Columna cervical | Inclinación lateral | 45° | |
| Columna cervical | Rotación | 60° | |
| Hombro | Flexión | 180° | |
| Hombro | Extensión | 60° | |
| Hombro | Abducción | 180° | |
| Hombro | Rotación interna | 70° | |
| Hombro | Rotación externa | 90° | |
| Codo | Flexión | 150° | |
| Codo | Extensión | 0° | |
| Antebrazo | Pronación | 80° | |
| Antebrazo | Supinación | 80° | |
| Muñeca y mano | Flexión | 80° | |
| Muñeca y mano | Extensión | 70° | |
| Muñeca y mano | Desviación radial | 20° | |
| Muñeca y mano | Desviación cubital | 30° | |
| Columna dorsolumbar | Flexión | 80° | |
| Columna dorsolumbar | Extensión | 25° | |
| Columna dorsolumbar | Inclinación lateral | 35° | |
| Columna dorsolumbar | Rotación | 45° | |
| Cadera y pelvis | Flexión | 120° | |
| Cadera y pelvis | Extensión | 30° | |
| Cadera y pelvis | Abducción | 45° | |
| Cadera y pelvis | Aducción | 30° | |
| Cadera y pelvis | Rotación interna | 45° | |
| Cadera y pelvis | Rotación externa | 45° | |
| Rodilla | Flexión | 135° | |
| Rodilla | Extensión | 0° | |
| Tobillo y pie | Dorsiflexión | 20° | |
| Tobillo y pie | Flexión plantar | 50° | |
| Tobillo y pie | Inversión | 35° | |
| Tobillo y pie | Eversión | 15° | |

## 2. Lectura del rango medido

Fuente: **criterio del proyecto**, sin fuente bibliográfica. Código: `RomEvaluation`; en el frontend, `rangeReading` (`assessment-rules.ts`), que aplica la misma regla.

| Regla | Valor | Validado por la clínica (Sí/No, fecha) |
|---|---|---|
| Porcentaje del normal | medido ÷ normal × 100, redondeado hacia abajo | |
| "Normal" | 90 % o más | |
| "Limitación leve" | de 70 % a 89 % | |
| "Limitación moderada" | de 50 % a 69 % | |
| "Limitación severa" | menos de 50 % | |
| Movimiento con normal de 0° (extensión de codo y rodilla) | negativo: "Déficit de N°"; 0: "Extensión completa"; positivo: "Hiperextensión de N°" | |

## 3. Fuerza muscular

Fuente: escala de Daniels (Hislop, Avers y Brown, *Daniels y Worthingham. Técnicas de balance muscular*), grados enteros de 0 a 5. Código: `ExaminationCatalog.MuscleGroup` (21 grupos musculares por región, con lado cuando corresponde).

| Ítem | Validado por la clínica (Sí/No, fecha) |
|---|---|
| Escala de 0 a 5, sin grados intermedios (+/−) | |
| Lista de grupos musculares por región | |

## 4. Escalas funcionales: bandas de interpretación

Los cuestionarios tienen derechos de autor y **nunca se reproducen**: el sistema solo guarda el puntaje que el fisioterapeuta calcula con el cuestionario de la clínica. Código: `ExaminationCatalog.FunctionalScale`. Ambos límites de cada banda se incluyen.

| Escala | Rango | Bandas | Fuente | Validado por la clínica (Sí/No, fecha) |
|---|---|---|---|---|
| Oswestry (ODI) | 0–100 % | 0–20 mínima; 20,1–40 moderada; 40,1–60 severa; 60,1–80 incapacitante; 80,1–100 postrado o exagerando los síntomas | Fairbank y Pynsent, *Spine* 2000;25(22):2940-2952 | |
| NDI | 0–50 puntos | 0–4 sin discapacidad; 4,1–14 leve; 14,1–24 moderada; 24,1–34 severa; 34,1–50 completa | Vernon y Mior, *J Manipulative Physiol Ther* 1991;14(7):409-415 | |
| Lysholm | 0–100 puntos (más es mejor) | 0–64,9 malo; 65–83,9 regular; 84–94,9 bueno; 95–100 excelente | Tegner y Lysholm, *Clin Orthop Relat Res* 1985;(198):43-49 | |
| QuickDASH | 0–100 puntos | **Sin bandas** (ajuste de Daniel): se muestra el puntaje y su cambio frente a la valoración inicial | — | |
| LEFS | 0–80 puntos (más es mejor) | **Sin bandas**: puntaje y cambio frente a la valoración inicial | — | |

## 5. Cambio mínimo clínicamente importante (MCID)

Se configura en `application.yml` (`app.assessments.*`, `AppProperties.Assessments`). La interfaz lo muestra como "Cambio mínimo importante: N puntos (a validar)" y marca el cambio como relevante cuando lo alcanza en la dirección de la mejoría.

| Escala | Propiedad | Valor | Fuente | Validado por la clínica (Sí/No, fecha) |
|---|---|---|---|---|
| QuickDASH | `app.assessments.quick-dash-minimal-important-change` | 8 puntos | Mintken y col., *J Shoulder Elbow Surg* 2009;18(6):920-926 | |
| LEFS | `app.assessments.lefs-minimal-important-change` | 9 puntos | Binkley y col., *Phys Ther* 1999;79(4):371-383 | |

## 6. Banderas rojas y amarillas

Código: `AnamnesisCatalog.ClinicalFlag`. Una bandera roja positiva muestra "Derivación médica sugerida" en la cabecera de la valoración; el sistema no deriva ni bloquea la atención. Las banderas amarillas son de uso interno del fisioterapeuta: nunca salen en el portal ni en la exportación de la recepción, y en la exportación clínica van con la etiqueta "Uso interno del fisioterapeuta".

| Grupo | Banderas | Fuente | Validado por la clínica (Sí/No, fecha) |
|---|---|---|---|
| Rojas | Pérdida de peso inexplicada, fiebre, antecedente de cáncer, dolor nocturno no mecánico, alteración de esfínteres, anestesia en silla de montar, déficit neurológico progresivo, trauma mayor | Finucane y col., *International Framework for Red Flags for Potential Serious Spinal Pathologies* (IFOMPT), *J Orthop Sports Phys Ther* 2020;50(7):350-372 | |
| Amarillas | Miedo y evitación, catastrofización, baja expectativa de recuperación, conflicto laboral | Kendall, Linton y Main, *Guide to Assessing Psychosocial Yellow Flags in Acute Low Back Pain* (ACC, Nueva Zelanda, 1997) | |

## 7. Contraindicaciones de los antecedentes

Código: `clinicalrecords.Contraindication` (Sí/No en "Antecedentes"); la cabecera de la valoración las muestra como alerta.

| Contraindicación | Validado por la clínica (Sí/No, fecha) |
|---|---|
| Marcapasos | |
| Embarazo | |
| Implantes metálicos | |
| Cáncer activo | |
| Alteración de la sensibilidad | |
| Anticoagulación o trastorno de la coagulación (MEJ-18) | |
| Trombosis venosa profunda (actual o reciente) (MEJ-18) | |
| Epilepsia o crisis convulsivas (MEJ-18) | |

Las tres de MEJ-18 quedan vacías ("no preguntado") en los antecedentes registrados antes de V27.

**Matriz de contraindicaciones por equipo:** sección 12 (MEJ-12; ampliada en MEJ-18).

## 8. Intervenciones del plan

Fuente: **criterio del proyecto** y, desde MEJ-18, las técnicas que pidió el dueño de la clínica (Jira RHE-105). Código: `PlanCatalog.Intervention` y `PlanCatalog.InterventionGroup`. El tipo de equipo sugiere la reserva de MEJ-12 (en la sesión, el equipo usado siempre es opcional); una intervención invasiva exige el consentimiento informado del procedimiento ("Consentimientos del procedimiento"). "Terapia manual" y "Ejercicio terapéutico" se conservan como opciones genéricas de su grupo.

| Grupo | Intervención | Equipo | Invasiva | Validado por la clínica (Sí/No, fecha) |
|---|---|---|---|---|
| Terapia manual | Terapia manual | — | No | |
| Terapia manual | Masaje descontracturante (MEJ-18) | — | No | |
| Ejercicio terapéutico | Ejercicio terapéutico | — | No | |
| Ejercicio terapéutico | Fortalecimiento; Estiramiento; Movilidad activa; Movilidad pasiva (MEJ-18) | — | No | |
| Ejercicio terapéutico | Ejercicios en jaula de Rocher (MEJ-18) | Jaula de Rocher | No | |
| Ejercicio terapéutico | Ejercicio en bicicleta estática (MEJ-18) | Bicicleta estática | No | |
| Neurorrehabilitación y equilibrio | Entrenamiento de marcha (MEJ-18) | Caminadora (opcional) | No | |
| Neurorrehabilitación y equilibrio | Ejercicios neurológicos; Ejercicios de coordinación; Ejercicios de equilibrio; Ejercicios con pelota de Bobath (MEJ-18) | — | No | |
| Neurorrehabilitación y equilibrio | Terapia con realidad virtual (MEJ-18) | Realidad virtual | No | |
| Agentes físicos y equipos | Corrientes analgésicas (TENS) (antes "TENS / electroterapia") | Electroterapia | No | |
| Agentes físicos y equipos | Corrientes de estimulación (EMS) (MEJ-18) | Electroterapia | No | |
| Agentes físicos y equipos | Ultrasonido | Ultrasonido | No | |
| Agentes físicos y equipos | Láser | Láser | No | |
| Agentes físicos y equipos | Magnetoterapia | Magnetoterapia | No | |
| Agentes físicos y equipos | Crioterapia | Crioterapia | No | |
| Agentes físicos y equipos | Termoterapia | Termoterapia | No | |
| Agentes físicos y equipos | Tracción | Tracción | No | |
| Agentes físicos y equipos | Terapia percutiva (MEJ-18) | Percutor de alta intensidad | No | |
| Agentes físicos y equipos | Masaje con masajeador (MEJ-18) | Masajeador | No | |
| Otras | Vendaje neuromuscular | — | No | |
| Otras | Punción seca | — | **Sí** | |
| Otras | Educación al paciente | — | No | |

**Material no reservable (MEJ-18):** pesas, bosu, pelota de Bobath y banda elástica (`PlanCatalog.Material`). Se elige en cada intervención de la sesión como "material usado"; no es un equipo de la agenda, no tiene reservas ni ocupación y el portal nunca lo recibe.

| Ítem | Validado por la clínica (Sí/No, fecha) |
|---|---|
| Lista de material: pesas, bosu, pelota de Bobath, banda elástica | |

## 9. Pruebas especiales

Fuente: **criterio del proyecto**. Solo se guarda el nombre y el resultado (+, −, no realizada); el procedimiento es conocimiento del fisioterapeuta. Código: `ExaminationCatalog.SpecialTest`.

| Región | Pruebas | Validado por la clínica (Sí/No, fecha) |
|---|---|---|
| Columna cervical | Spurling, distracción cervical | |
| Hombro | Neer, Hawkins-Kennedy, Jobe (lata vacía), Speed, brazo caído, aprehensión | |
| Codo | Cozen, Mill | |
| Muñeca y mano | Phalen, Tinel en el carpo, Finkelstein | |
| Columna dorsolumbar | Lasègue, Slump, inestabilidad en prono | |
| Cadera y pelvis | FABER (Patrick), FADIR, Thomas, Trendelenburg | |
| Rodilla | Lachman, cajón anterior, cajón posterior, McMurray, estrés en valgo, estrés en varo | |
| Tobillo y pie | Cajón anterior de tobillo, Thompson | |

## 10. Mapa corporal del dolor (MEJ-09)

Fuente: **criterio del proyecto**. La silueta es propia (polígonos simples, sin figuras de terceros) y divide el cuerpo en 51 zonas: 26 en el frente y 25 en la espalda. Código: `BodyZone` (backend) y `shared/body-chart/body-zones.ts` (frontend); `BodyZoneCatalogTests` comprueba que coinciden.

| Ítem | Valor | Validado por la clínica (Sí/No, fecha) |
|---|---|---|
| Zonas del frente | Cabeza y cara; cuello (anterior); hombro, pecho, brazo (anterior), pliegue del codo, antebrazo (anterior), muñeca y palma, cadera e ingle, muslo (anterior), rodilla, pierna (anterior), tobillo y pie, de cada lado; abdomen superior e inferior | |
| Zonas de la espalda | Cabeza (posterior); columna cervical, dorsal y lumbar; sacro y cóccix; hombro y escápula (posterior), brazo (posterior), codo (posterior), antebrazo (posterior), muñeca y dorso de la mano, glúteo, muslo (posterior), hueco poplíteo, pantorrilla, talón y tendón de Aquiles, de cada lado | |
| Regiones que agrupan las zonas | Cabeza y cuello; columna; hombro y brazo; codo y antebrazo; muñeca y mano; tórax; abdomen; cadera y pelvis; muslo y rodilla; pierna, tobillo y pie | |
| Tipos de dolor | Sordo, punzante, quemante, hormigueo, entumecimiento, rigidez | |
| Patrón y profundidad | Constante o intermitente; superficial o profundo | |
| Escala de color | EVA de 0 (verde, sin dolor) a 10 (rojo intenso), un color por punto; el número se muestra siempre junto al color | |
| Intensidad al tocar una zona | EVA 5, que el fisioterapeuta ajusta | |

## 11. Sesiones SOAP y reevaluaciones (MEJ-10)

Fuente: **criterio del proyecto**. Las plantillas de ejercicios son genéricas y con texto propio: no reproducen protocolos ni imágenes de terceros. Código: `PlanCatalog.HomeExercise`, `SoapDetails` (sesión), `ReassessmentStatus` y `GoalProgress` (reevaluación), y `app.assessments.reassessment-every` en `application.yml`.

| Ítem | Valor | Validado por la clínica (Sí/No, fecha) |
|---|---|---|
| Ejercicios para casa: columna cervical | Retracción cervical; isométricos de cuello | |
| Ejercicios para casa: hombro y muñeca | Retracción escapular; péndulo de hombro; deslizamiento del brazo en la pared; rotación externa con banda elástica; estiramiento de flexores de muñeca; apretar una pelota blanda | |
| Ejercicios para casa: columna y cadera | Basculación pélvica acostado; flexión y extensión de espalda en cuatro apoyos; puente de glúteos; elevar brazo y pierna opuestos en cuatro apoyos; rodilla al pecho | |
| Ejercicios para casa: rodilla, tobillo y pie | Contracción isométrica de cuádriceps; elevación de la pierna recta; deslizamiento del talón; sentarse y pararse de una silla; estiramiento de isquiotibiales; elevación de talones; bombeo de tobillo; equilibrio sobre un pie | |
| Ejercicios para casa: estiramiento (MEJ-18) | Estiramiento de cuádriceps de pie; de gemelos en la pared; de piriforme; de pectorales en el marco de la puerta; lateral de cuello | |
| Ejercicios para casa: fortalecimiento (MEJ-18) | Flexiones contra la pared; media sentadilla; almeja (abducción de cadera de lado); remo con banda elástica | |
| Ejercicios para casa: equilibrio (MEJ-18) | Pararse con un pie delante del otro; caminar talón-punta; transferencia de peso de lado a lado | |
| Dosis de un ejercicio | De 1 a 10 series, de 1 a 100 repeticiones y de 1 a 5 veces al día; el formulario propone 3 series de 10 repeticiones, 2 veces al día | |
| Duración de una intervención aplicada | De 1 a 120 minutos; el formulario propone 10 | |
| Mediciones clave de la sesión | Los mismos movimientos (grados, de -90 a 200) y grupos musculares (Daniels, 0 a 5) de las secciones 1 y 3 | |
| Comparado con la sesión anterior y tolerancia | Mejor, igual o peor; buena, regular o mala | |
| Reevaluación | Cada **6** sesiones realizadas desde la última valoración (valor de la clínica, `app.assessments.reassessment-every`); cada plan puede fijar de 1 a 30 | |
| Sugerencia de "Logrado" de un objetivo | EVA: la actual en la meta o por debajo. Grados: el mejor rango (activo, o pasivo sin activo, de cualquier lado) de la valoración más reciente que midió el movimiento, en la meta o por encima. Escala: el último puntaje en la meta o por debajo si un puntaje mayor es peor (Oswestry, NDI, QuickDASH) y en la meta o por encima si no (Lysholm, LEFS). Otra métrica: nunca se sugiere. El fisioterapeuta confirma cada objetivo. | |

## 12. Contraindicaciones por tipo de equipo (MEJ-12)

Fuente: **criterio del proyecto, a validar por la clínica** (D73 y, desde MEJ-18, D49). Cruza las ocho contraindicaciones de los antecedentes (sección 7) con los trece tipos de equipo. Al reservar un equipo, si el paciente tiene alguna de las contraindicaciones marcadas para su tipo, el sistema **avisa** y el fisioterapeuta confirma que las revisó; **nunca bloquea** la reserva. La confirmación queda registrada (quién y cuándo) y auditada. Cada tipo lista sus contraindicaciones una por una: una contraindicación nueva nunca se suma sola a un tipo. Código: `equipment.domain.ContraindicationMatrix`.

| Tipo de equipo | Marcapasos | Embarazo | Implantes metálicos | Cáncer activo | Sensibilidad alterada | Anticoagulación | TVP | Epilepsia | Validado por la clínica (Sí/No, fecha) |
|---|---|---|---|---|---|---|---|---|---|
| Electroterapia (corrientes analgésicas y de estimulación) | x | x | | x | x | | x | x | |
| Ultrasonido | x | x | x | x | x | | x | | |
| Láser | | x | | x | | | | | |
| Magnetoterapia | x | x | x | x | | | | | |
| Termoterapia | | x | | x | x | | x | | |
| Crioterapia | | | | | x | | | | |
| Tracción | | x | x | x | | | | | |
| Percutor de alta intensidad (MEJ-18) | | x | | x | x | x | x | | |
| Masajeador (MEJ-18) | | | | x | x | x | x | | |
| Realidad virtual (MEJ-18) | | | | | | | | x | |
| Jaula de Rocher, caminadora, bicicleta estática (MEJ-18) | | | | | | | | | |

**Evidencia de MEJ-18, a validar por la clínica** (no reemplaza el criterio clínico):

- **TVP con masaje y percusión.** Un reporte de caso describe una tromboembolia venosa tras un masaje profundo vigoroso de las piernas en un hombre sano de 67 años (*Physician and Sportsmedicine*, 2010, [PubMed 21150153](https://pubmed.ncbi.nlm.nih.gov/21150153/)). El fabricante de percutores Therabody incluye la trombosis venosa profunda entre las contraindicaciones de sus equipos, aunque en otra sección la lista como precaución ([precauciones y contraindicaciones de Therabody](https://www.therabody.com/us/en-us/precautions-and-contraindications.html)).
- **Anticoagulación.** Aparece como precaución en guías no revisadas por pares; en la misma página de Therabody, los "medicamentos que adelgazan la sangre" figuran en el grupo de otros productos, no en el de los percutores. Por eso es la entrada que más necesita la validación de la clínica.
- **Epilepsia con realidad virtual.** Una minirrevisión de 2025 sobre realidad virtual en la rehabilitación tras un ACV considera la epilepsia fotosensible una contraindicación absoluta, aunque no reporta casos ([PMC12440349](https://www.ncbi.nlm.nih.gov/pmc/articles/PMC12440349/)). Una revisión de 2020 sobre la visión 3D y la realidad virtual en niños concluye que el riesgo es bajo ([PMC7023866](https://pmc.ncbi.nlm.nih.gov/articles/PMC7023866)). El sistema solo avisa.
- **TVP en electroterapia, ultrasonido y termoterapia; epilepsia en electroterapia.** Criterio del proyecto, por precaución.

| Ítem | Valor | Validado por la clínica (Sí/No, fecha) |
|---|---|---|
| Efecto del aviso | Solo avisa; el fisioterapeuta marca "Revisé las contraindicaciones y decido usar el equipo" para reservar | |
| Ventana de una reserva | Dentro del horario de la cita, en pasos de 5 minutos; el formulario propone la cita entera | |

## Catálogo CIF

El diagnóstico fisioterapéutico usa un subconjunto de 29 categorías de la Clasificación Internacional del Funcionamiento, de la Discapacidad y de la Salud (CIF) de la Organización Mundial de la Salud (OMS, 2001), con licencia CC BY-NC-SA 3.0 IGO, para uso académico no comercial (atribución en `docs/compliance/lopdp.md`). Código: `PlanCatalog.IcfItem`.

| Ítem | Validado por la clínica (Sí/No, fecha) |
|---|---|
| Selección de las 29 categorías (b, s y d) y sus títulos en español | |
