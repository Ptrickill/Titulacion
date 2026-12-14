-- =====================================================================
-- Rehab Elite - V25: ICD-10 catalog for physiotherapy (MEJ-19, RHE-106)
-- Adds 118 codes frequent in physiotherapy (musculoskeletal, neurological,
-- gait and post-surgical) and corrects 8 descriptions of V2.
-- Source of every code and description: ICD-10 Volume 1, Spanish edition
-- of the Pan American Health Organization (PAHO/WHO), Scientific
-- Publication No. 554, copied verbatim (without inclusion or exclusion
-- notes). Blocks and source in docs/catalogs/cie10.md.
-- Descriptions are user-facing and therefore stay in Spanish.
-- No treatment changes: a code is never removed nor renamed.
-- =====================================================================

-- V2 descriptions that differ from the PAHO text (D35)
UPDATE icd10_diagnoses SET description = 'Trastornos rotulofemorales' WHERE code = 'M22.2';
UPDATE icd10_diagnoses SET description = 'Trastornos de disco lumbar y otros, con radiculopatía' WHERE code = 'M51.1';
UPDATE icd10_diagnoses
SET description = 'Esguinces y torceduras que comprometen el ligamento cruzado (anterior) (posterior) de la rodilla'
WHERE code = 'S83.5';
UPDATE icd10_diagnoses SET description = 'Esguinces y torceduras del tobillo' WHERE code = 'S93.4';
UPDATE icd10_diagnoses SET description = 'Fractura del cuello de fémur' WHERE code = 'S72.0';
UPDATE icd10_diagnoses
SET description = 'Secuelas de accidente vascular encefálico, no especificado como hemorrágico o isquémico'
WHERE code = 'I69.4';
UPDATE icd10_diagnoses SET description = 'Presencia de implante ortopédico articular' WHERE code = 'Z96.6';
UPDATE icd10_diagnoses SET description = 'Otros cuidados especificados posteriores a la ortopedia' WHERE code = 'Z47.8';

INSERT INTO icd10_diagnoses (code, description) VALUES
    -- Spine
    ('M40.2', 'Otras cifosis y las no especificadas'),
    ('M43.1', 'Espondilolistesis'),
    ('M45',   'Espondilitis anquilosante'),
    ('M47.1', 'Otras espondilosis con mielopatía'),
    ('M47.2', 'Otras espondilosis con radiculopatía'),
    ('M48.0', 'Estenosis espinal'),
    ('M50.2', 'Otros desplazamientos de disco cervical'),
    ('M51.2', 'Otros desplazamientos especificados de disco intervertebral'),
    ('M53.0', 'Síndrome cervicocraneal'),
    ('M53.2', 'Inestabilidad de la columna vertebral'),
    ('M54.1', 'Radiculopatía'),
    ('M54.3', 'Ciática'),
    ('M54.6', 'Dolor en la columna dorsal'),
    ('M54.9', 'Dorsalgia, no especificada'),
    ('M96.1', 'Síndrome postlaminectomía, no clasificado en otra parte'),
    -- Arthrosis and joints
    ('M15.0', '(Osteo)artrosis primaria generalizada'),
    ('M16.0', 'Coxartrosis primaria, bilateral'),
    ('M16.1', 'Otras coxartrosis primarias'),
    ('M16.9', 'Coxartrosis, no especificada'),
    ('M17.0', 'Gonartrosis primaria, bilateral'),
    ('M17.1', 'Otras gonartrosis primarias'),
    ('M18.1', 'Otras artrosis primarias de la primera articulación carpometacarpiana'),
    ('M19.0', 'Artrosis primaria de otras articulaciones'),
    ('M19.9', 'Artrosis, no especificada'),
    ('M20.1', 'Hallux valgus (adquirido)'),
    ('M21.4', 'Pie plano [pes planus] (adquirido)'),
    ('M24.5', 'Contractura articular'),
    ('M25.5', 'Dolor en articulación'),
    ('M25.6', 'Rigidez articular, no clasificada en otra parte'),
    -- Soft tissues
    ('M62.5', 'Atrofia y desgaste musculares, no clasificados en otra parte'),
    ('M65.3', 'Dedo en gatillo'),
    ('M65.4', 'Tenosinovitis de estiloides radial [de Quervain]'),
    ('M70.2', 'Bursitis del olécranon'),
    ('M70.4', 'Otras bursitis prerrotulianas'),
    ('M70.6', 'Bursitis del trocánter'),
    ('M75.2', 'Tendinitis del bíceps'),
    ('M75.3', 'Tendinitis calcificante del hombro'),
    ('M76.3', 'Síndrome del tendón del tensor de la fascia lata'),
    ('M76.5', 'Tendinitis rotuliana'),
    ('M77.0', 'Epicondilitis media'),
    ('M79.6', 'Dolor en miembro'),
    -- Sprains, dislocations and tendons
    ('S13.4', 'Esguinces y torceduras de la columna cervical'),
    ('S33.5', 'Esguinces y torceduras de la columna lumbar'),
    ('S43.0', 'Luxación de la articulación del hombro'),
    ('S43.4', 'Esguinces y torceduras de la articulación del hombro'),
    ('S46.0', 'Traumatismo del tendón del manguito rotatorio del hombro'),
    ('S63.5', 'Esguince y torcedura de la muñeca'),
    ('S83.0', 'Luxación de la rótula'),
    ('S83.4', 'Esguinces y torceduras que comprometen los ligamentos laterales (externo) (interno) de la rodilla'),
    ('S83.6', 'Esguinces y torceduras de otras partes y las no especificadas de la rodilla'),
    ('S86.0', 'Traumatismo del tendón de Aquiles'),
    -- Fractures
    ('S22.0', 'Fractura de vértebra torácica'),
    ('S32.0', 'Fractura de vértebra lumbar'),
    ('S42.0', 'Fractura de la clavícula'),
    ('S42.3', 'Fractura de la diáfisis del húmero'),
    ('S52.6', 'Fractura de la epífisis inferior del cúbito y del radio'),
    ('S62.0', 'Fractura del hueso escafoides [navicular] de la mano'),
    ('S72.1', 'Fractura pertrocanteriana'),
    ('S72.3', 'Fractura de la diáfisis del fémur'),
    ('S82.0', 'Fractura de la rótula'),
    ('S82.1', 'Fractura de la epífisis superior de la tibia'),
    ('S82.2', 'Fractura de la diáfisis de la tibia'),
    ('S82.5', 'Fractura del maléolo interno'),
    ('S82.8', 'Fractura de otras partes de la pierna'),
    ('S92.0', 'Fractura del calcáneo'),
    ('S92.3', 'Fractura de hueso del metatarso'),
    -- Neurological: stroke
    ('I61.9', 'Hemorragia intraencefálica, no especificada'),
    ('I63.9', 'Infarto cerebral, no especificado'),
    ('I64',   'Accidente vascular encefálico agudo, no especificado como hemorrágico o isquémico'),
    ('I69.0', 'Secuelas de hemorragia subaracnoidea'),
    ('I69.1', 'Secuelas de hemorragia intraencefálica'),
    ('I69.8', 'Secuelas de otras enfermedades cerebrovasculares y de las no especificadas'),
    -- Neurological: hemiplegia, paraplegia and tetraplegia
    ('G81.0', 'Hemiplejía flácida'),
    ('G81.1', 'Hemiplejía espástica'),
    ('G81.9', 'Hemiplejía, no especificada'),
    ('G82.0', 'Paraplejía flácida'),
    ('G82.1', 'Paraplejía espástica'),
    ('G82.2', 'Paraplejía, no especificada'),
    ('G82.3', 'Cuadriplejía flácida'),
    ('G82.4', 'Cuadriplejía espástica'),
    ('G82.5', 'Cuadriplejía, no especificada'),
    -- Neurological: spinal cord
    ('S14.1', 'Otros traumatismos de la médula espinal cervical y los no especificados'),
    ('S24.1', 'Otros traumatismos y los no especificados de la médula espinal torácica'),
    ('S34.1', 'Otro traumatismo de la médula espinal lumbar'),
    ('T91.3', 'Secuelas de traumatismo de la médula espinal'),
    -- Neurological: other
    ('T90.5', 'Secuelas de traumatismo intracraneal'),
    ('G21.9', 'Parkinsonismo secundario, no especificado'),
    ('G12.2', 'Enfermedades de las neuronas motoras'),
    ('G61.0', 'Síndrome de Guillain-Barré'),
    ('G62.9', 'Polineuropatía, no especificada'),
    ('G80.0', 'Parálisis cerebral espástica'),
    ('G80.1', 'Diplejía espástica'),
    ('G80.9', 'Parálisis cerebral infantil, sin otra especificación'),
    ('G93.1', 'Lesión cerebral anóxica, no clasificada en otra parte'),
    ('G51.0', 'Parálisis de Bell'),
    ('G54.0', 'Trastornos del plexo braquial'),
    ('G56.2', 'Lesión del nervio cubital'),
    ('G57.0', 'Lesión del nervio ciático'),
    ('G57.3', 'Lesión del nervio ciático poplíteo externo'),
    -- Gait and balance
    ('R26.0', 'Marcha atáxica'),
    ('R26.1', 'Marcha paralítica'),
    ('R26.2', 'Dificultad para caminar, no clasificada en otra parte'),
    ('R26.8', 'Otras anormalidades de la marcha y de la movilidad y las no especificadas'),
    ('R27.0', 'Ataxia, no especificada'),
    ('R42',   'Mareo y desvanecimiento'),
    ('H81.1', 'Vértigo paroxístico benigno'),
    -- Post-surgical states and other
    ('Z47.0', 'Cuidados posteriores a la extracción de placa u otro dispositivo de fijación interna en fractura'),
    ('Z47.9', 'Cuidado posterior a la ortopedia, no especificado'),
    ('Z50.1', 'Otras terapias físicas'),
    ('Z54.0', 'Convalecencia consecutiva a cirugía'),
    ('Z89.5', 'Ausencia adquirida de pierna a nivel de o debajo de la rodilla'),
    ('Z89.6', 'Ausencia adquirida de pierna por arriba de la rodilla'),
    ('Z96.7', 'Presencia de otros implantes de tendones y huesos'),
    ('Z98.1', 'Estado de artrodesis'),
    ('T84.0', 'Complicación mecánica de prótesis articular interna'),
    ('I89.0', 'Linfedema, no clasificado en otra parte'),
    ('I97.2', 'Síndrome de linfedema postmastectomía'),
    ('N39.3', 'Incontinencia urinaria por tensión')
ON CONFLICT (code) DO NOTHING;
