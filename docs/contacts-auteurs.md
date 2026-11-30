# Contacts des auteurs : brouillons

Messages à envoyer aux auteurs des projets dont s'inspire Td5 Passerelle. **Ce sont des brouillons : rien n'a été envoyé.** Le suivi des envois se fait dans l'issue « Contact des auteurs ».

| Auteur | Canal envisagé | État |
| --- | --- | --- |
| EA2EGA (Ekaitza_Itzali) | Issue GitHub sur EA2EGA/Ekaitza_Itzali | Brouillon |
| Luca72 (Td5MapEditor, td5opencom, émulateur Td5) | Issue GitHub sur Luca72/Td5MapEditor | Brouillon |
| BennehBoy (LRDuinoTD5, émulateurs Td5, td5opencomstm32) | Issue GitHub sur BennehBoy/LRDuinoTD5 | Brouillon |
| Paul, DiscoTd5 (td5keygen) | paul@discotd5.com | Brouillon |
| Andrew Revill (outils MEMS3) | Formulaire ou adresse de contact de andrewrevill.co.uk | Brouillon |

---

## EA2EGA (Ekaitza_Itzali)

**Subject: Ekaitza_Itzali and an open source Td5 diagnostic gateway**

Hello,

I am starting Td5 Passerelle (https://github.com/ProtoGulix/td5-passerelle), an open source ESP32 gateway and web app for diagnosing Land Rover Td5 ECUs, licensed under GPL-3.0-or-later.

Ekaitza_Itzali has been one of the most useful references for understanding the protocol. It is forked and included as a read-only submodule, credited in our SOURCES.md, and our protocol notes cite the frames we learned from it, with the file they come from. We do not copy any of your code.

The repository itself has no LICENSE file, although the Python files carry a BSD 2-Clause header. Would you consider adding a LICENSE file at the root, so the terms are clear for everyone? If you would be happy for parts of your code to be reused in a GPL-3.0 project, please say so explicitly.

Also, let me know if you would like to be associated with the project in any way, or if you would rather be credited differently.

Thank you for publishing your work.

Best regards,
ProtoGulix

> **Traduction**
>
> **Objet : Ekaitza_Itzali et une passerelle de diagnostic Td5 open source**
>
> Bonjour,
>
> Je lance Td5 Passerelle (https://github.com/ProtoGulix/td5-passerelle), une passerelle ESP32 et une application web open source pour le diagnostic des calculateurs Land Rover Td5, sous licence GPL-3.0-or-later.
>
> Ekaitza_Itzali est l'une des références les plus utiles pour comprendre le protocole. Il est forké et inclus comme sous-module en lecture seule, cité dans notre SOURCES.md, et nos notes de protocole citent les trames apprises grâce à lui, avec le fichier d'origine. Nous ne copions aucun code.
>
> Le dépôt n'a pas de fichier LICENSE, bien que les fichiers Python portent un en-tête BSD 2 clauses. Accepteriez-vous d'ajouter un fichier LICENSE à la racine, pour que les conditions soient claires pour tous ? Si vous acceptez que des parties de votre code soient reprises dans un projet GPL-3.0, merci de le dire explicitement.
>
> Dites-moi aussi si vous souhaitez être associé au projet d'une manière ou d'une autre, ou être cité autrement.
>
> Merci d'avoir publié votre travail.
>
> Cordialement,
> ProtoGulix

---

## Luca72 (Td5MapEditor, td5opencom, émulateur Td5)

**Subject: Td5MapEditor, td5opencom and an open source Td5 diagnostic gateway**

Hello Luca,

I am starting Td5 Passerelle (https://github.com/ProtoGulix/td5-passerelle), an open source ESP32 gateway and web app for diagnosing Land Rover Td5 ECUs, licensed under GPL-3.0-or-later.

Your work underpins much of what the community knows about the Td5: Td5MapEditor, td5opencom and your Arduino ECU emulator, through BennehBoy's ports. Td5MapEditor and td5opencomstm32 are forked and included as read-only submodules, and credited in our SOURCES.md. We do not copy any code.

Two questions:

1. If we ever wanted to reuse parts of td5opencom or of the emulator, would you agree to them being used under GPL-3.0-or-later? Several files in the STM32 port carry an LGPL 2.1 header without a named author, and I would rather ask than guess.
2. Is the original td5opencom and emulator code still available somewhere other than luca72.xoom.it?

And of course, let me know if you would like to be associated with the project.

Thank you for all this work.

Best regards,
ProtoGulix

> **Traduction**
>
> **Objet : Td5MapEditor, td5opencom et une passerelle de diagnostic Td5 open source**
>
> Bonjour Luca,
>
> Je lance Td5 Passerelle (https://github.com/ProtoGulix/td5-passerelle), une passerelle ESP32 et une application web open source pour le diagnostic des calculateurs Land Rover Td5, sous licence GPL-3.0-or-later.
>
> Votre travail est à la base d'une grande partie de ce que la communauté sait du Td5 : Td5MapEditor, td5opencom et votre émulateur d'ECU Arduino, à travers les portages de BennehBoy. Td5MapEditor et td5opencomstm32 sont forkés et inclus comme sous-modules en lecture seule, et cités dans notre SOURCES.md. Nous ne copions aucun code.
>
> Deux questions :
>
> 1. Si nous voulions un jour reprendre des parties de td5opencom ou de l'émulateur, accepteriez-vous qu'elles soient utilisées sous GPL-3.0-or-later ? Plusieurs fichiers du portage STM32 portent un en-tête LGPL 2.1 sans auteur nommé, et je préfère demander que supposer.
> 2. Le code d'origine de td5opencom et de l'émulateur est-il encore disponible ailleurs que sur luca72.xoom.it ?
>
> Et bien sûr, dites-moi si vous souhaitez être associé au projet.
>
> Merci pour tout ce travail.
>
> Cordialement,
> ProtoGulix

---

## BennehBoy (LRDuinoTD5, émulateurs Td5, td5opencomstm32)

**Subject: LRDuinoTD5, Td5 ECU emulators and an open source Td5 diagnostic gateway**

Hello,

I am starting Td5 Passerelle (https://github.com/ProtoGulix/td5-passerelle), an open source ESP32 gateway and web app for diagnosing Land Rover Td5 ECUs, licensed under GPL-3.0-or-later.

LRDuinoTD5, TD5EcuEmulator, TD5EcuEmulatorMM and td5opencomstm32 are forked and included as read-only submodules, and credited in our SOURCES.md. The emulators in particular would be very useful for bench testing. We do not copy any code.

The licensing is unclear to me: LRDuinoTD5's README says Beerware, td5comm.cpp has an LGPL 2.1 header, and the emulators have no licence at all. Would you agree to your code being reused under GPL-3.0-or-later if we needed it, or would you consider adding a LICENSE file to these repositories?

Let me know too if you would like to be associated with the project.

Thank you for sharing all of this.

Best regards,
ProtoGulix

> **Traduction**
>
> **Objet : LRDuinoTD5, émulateurs d'ECU Td5 et une passerelle de diagnostic Td5 open source**
>
> Bonjour,
>
> Je lance Td5 Passerelle (https://github.com/ProtoGulix/td5-passerelle), une passerelle ESP32 et une application web open source pour le diagnostic des calculateurs Land Rover Td5, sous licence GPL-3.0-or-later.
>
> LRDuinoTD5, TD5EcuEmulator, TD5EcuEmulatorMM et td5opencomstm32 sont forkés et inclus comme sous-modules en lecture seule, et cités dans notre SOURCES.md. Les émulateurs en particulier seraient très utiles pour les essais sur banc. Nous ne copions aucun code.
>
> Les licences ne sont pas claires pour moi : le README de LRDuinoTD5 indique Beerware, td5comm.cpp a un en-tête LGPL 2.1, et les émulateurs n'ont aucune licence. Accepteriez-vous que votre code soit repris sous GPL-3.0-or-later si nous en avions besoin, ou d'ajouter un fichier LICENSE à ces dépôts ?
>
> Dites-moi aussi si vous souhaitez être associé au projet.
>
> Merci d'avoir partagé tout cela.
>
> Cordialement,
> ProtoGulix

---

## Paul, DiscoTd5 (td5keygen)

**À : paul@discotd5.com**

**Subject: td5keygen and an open source Td5 diagnostic gateway**

Hello Paul,

I am starting Td5 Passerelle (https://github.com/ProtoGulix/td5-passerelle), an open source ESP32 gateway and web app for diagnosing Land Rover Td5 ECUs, licensed under GPL-3.0-or-later.

td5keygen is forked and included as a read-only submodule, and your work (td5keygen and the TunerPro definitions on discotd5.com) is credited in our SOURCES.md. Our protocol notes point to your keygen but do not reproduce the algorithm.

BSD 2-Clause is compatible with GPL-3.0, so reusing the keygen with your notice kept would be allowed. I would still rather have your agreement before doing so: are you comfortable with the key algorithm being included in a GPL-3.0 project, or would you prefer it to stay in a separate module that keeps your notice?

Let me know too if you would like to be associated with the project.

Thank you for your work on the Td5.

Best regards,
ProtoGulix

> **Traduction**
>
> **Objet : td5keygen et une passerelle de diagnostic Td5 open source**
>
> Bonjour Paul,
>
> Je lance Td5 Passerelle (https://github.com/ProtoGulix/td5-passerelle), une passerelle ESP32 et une application web open source pour le diagnostic des calculateurs Land Rover Td5, sous licence GPL-3.0-or-later.
>
> td5keygen est forké et inclus comme sous-module en lecture seule, et votre travail (td5keygen et les définitions TunerPro de discotd5.com) est cité dans notre SOURCES.md. Nos notes de protocole renvoient à votre keygen sans reproduire l'algorithme.
>
> La licence BSD 2 clauses est compatible avec la GPL-3.0 : reprendre le keygen en conservant votre notice serait donc permis. Je préfère malgré tout avoir votre accord avant : êtes-vous d'accord pour que l'algorithme de clé soit intégré dans un projet GPL-3.0, ou préférez-vous qu'il reste dans un module séparé conservant votre notice ?
>
> Dites-moi aussi si vous souhaitez être associé au projet.
>
> Merci pour votre travail sur le Td5.
>
> Cordialement,
> ProtoGulix

---

## Andrew Revill (outils MEMS3)

**Subject: Your MEMS3 / Td5 work and an open source Td5 diagnostic gateway**

Hello Andrew,

I am starting Td5 Passerelle (https://github.com/ProtoGulix/td5-passerelle), an open source ESP32 gateway and web app for diagnosing Land Rover Td5 ECUs, licensed under GPL-3.0-or-later.

Your pages on MEMS3 internals, ECU recovery and the map and firmware library are a key reference for the project, especially for the later work on maps. They are credited in our SOURCES.md by link only: we do not copy or redistribute any of your files or tools.

Would you be comfortable with the project describing Td5 behaviour that we first learned from your pages, in our own words and with a link to you? And if you would like to be associated with the project, or would rather be credited differently, please let me know.

Thank you for documenting all of this so thoroughly.

Best regards,
ProtoGulix

> **Traduction**
>
> **Objet : Vos travaux MEMS3 / Td5 et une passerelle de diagnostic Td5 open source**
>
> Bonjour Andrew,
>
> Je lance Td5 Passerelle (https://github.com/ProtoGulix/td5-passerelle), une passerelle ESP32 et une application web open source pour le diagnostic des calculateurs Land Rover Td5, sous licence GPL-3.0-or-later.
>
> Vos pages sur le fonctionnement interne des MEMS3, la récupération d'ECU et la bibliothèque de cartos et de firmwares sont une référence clé pour le projet, en particulier pour le futur travail sur les cartographies. Elles sont citées dans notre SOURCES.md, par lien uniquement : nous ne copions ni ne redistribuons aucun de vos fichiers ou outils.
>
> Accepteriez-vous que le projet décrive, avec ses propres mots et un lien vers vous, des comportements du Td5 appris d'abord sur vos pages ? Et si vous souhaitez être associé au projet, ou être cité autrement, dites-le-moi.
>
> Merci d'avoir documenté tout cela avec autant de soin.
>
> Cordialement,
> ProtoGulix
