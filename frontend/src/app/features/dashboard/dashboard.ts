import { Component } from '@angular/core';
import { CaseSummary } from '../casos/case-summary';

@Component({ imports: [CaseSummary], template: '<app-case-summary />' })
export class Dashboard {}
