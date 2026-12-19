import { Component, signal } from '@angular/core';
import { CatalogTableComponent } from './catalog/catalog-table.component';

@Component({
  imports: [CatalogTableComponent],
  selector: 'app-root',
  styleUrl: './app.css',
  templateUrl: './app.html',
})
export class App {

}
